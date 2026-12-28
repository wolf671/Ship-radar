package com.shipradar.ingest.infrastructure;

import com.shipradar.ingest.application.IngestProperties;
import com.shipradar.system.application.SystemProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The only class that calls Open Waters AIS, so that all calls share one limit. */
@Component
class OpenWatersApi {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration AREA_TIMEOUT = Duration.ofSeconds(30);
    /** A user waits for it. */
    private static final Duration VESSEL_TIMEOUT = Duration.ofSeconds(3);

    private final RestClient areas;
    private final RestClient vessels;
    private final JsonMapper json;
    private final String problem;
    private final CallLimit limit;
    private final ReconnectDelay delay = new ReconnectDelay();

    OpenWatersApi(RestClient.Builder builder, IngestProperties properties, SystemProperties system, JsonMapper json,
            @Value("${info.app.version}") String version) {
        IngestProperties.OpenWaters settings = properties.openWaters();
        this.json = json;
        this.limit = new CallLimit(settings.hasToken() ? 60 : 20);
        this.problem = system.offline() ? "Disabled: DEMO_MODE is offline" : settings.problem().orElse(null);
        RestClient.Builder common = builder.clone().baseUrl(settings.apiUrl().toString())
                .defaultHeader(HttpHeaders.ACCEPT_ENCODING, "gzip");
        if (problem == null) {
            common.defaultHeader(HttpHeaders.USER_AGENT, "ship-risk-radar/" + version + " (" + settings.contact() + ")");
            if (settings.hasToken()) {
                common.defaultHeaders(headers -> headers.setBearerAuth(settings.token()));
            }
        }
        this.areas = common.clone().requestFactory(requests(AREA_TIMEOUT)).build();
        this.vessels = common.clone().requestFactory(requests(VESSEL_TIMEOUT)).build();
    }

    private static JdkClientHttpRequestFactory requests(Duration readTimeout) {
        // Redirects are not followed: they could take the token to another server
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    /** Why nothing may be asked: offline mode, or no contact address. */
    Optional<String> problem() {
        return Optional.ofNullable(problem);
    }

    /** Zero when a call may be made now. It then counts as made. */
    Duration take(boolean area) {
        return limit.take(area, Instant.now());
    }

    /** After a successful {@link #take}. @throws RestClientException on any failure. Later calls then have to wait */
    JsonNode area(String bbox) {
        return get(areas, "/v1/vessels?kind=vessel&max_age=30m&bbox=" + bbox);
    }

    /** Null when Open Waters does not know the vessel. */
    JsonNode vessel(int mmsi) {
        return get(vessels, "/v1/vessels/%09d".formatted(mmsi));
    }

    private JsonNode get(RestClient client, String path) {
        if (problem != null) {
            throw new IllegalStateException(problem);
        }
        try {
            JsonNode answer = client.get().uri(path).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status == 404) {
                    return null;
                }
                if (status != 200) {
                    Duration wait = retryAfter(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
                    if (wait != null) {
                        limit.block(wait, Instant.now());
                    }
                    throw new RestClientException("Open Waters answered " + status);
                }
                // The JDK client does not unpack gzip by itself
                boolean gzip = "gzip".equalsIgnoreCase(response.getHeaders().getFirst(HttpHeaders.CONTENT_ENCODING));
                try (var body = gzip ? new GZIPInputStream(response.getBody()) : response.getBody()) {
                    return json.readTree(body);
                }
            });
            synchronized (delay) {
                delay.reset();
            }
            return answer;
        } catch (RuntimeException e) {
            synchronized (delay) {
                limit.block(delay.next(), Instant.now());
            }
            throw e;
        }
    }

    private static Duration retryAfter(String seconds) {
        return seconds != null && seconds.matches("\\d{1,6}") ? Duration.ofSeconds(Long.parseLong(seconds) + 1) : null;
    }
}
