package com.shipradar.ingest.infrastructure;

import com.shipradar.ingest.application.IngestProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.zip.GZIPInputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** REST access with the headers Digitraffic asks for. It answers 406 without gzip. */
@Component
class DigitrafficApi {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);

    private final RestClient restClient;
    private final JsonMapper json;

    DigitrafficApi(RestClient.Builder builder, IngestProperties properties, JsonMapper json) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        this.json = json;
        this.restClient = builder
                .baseUrl(properties.digitraffic().apiUrl().toString())
                .requestFactory(requestFactory)
                .defaultHeader("Digitraffic-User", properties.digitraffic().user())
                .defaultHeader(HttpHeaders.ACCEPT_ENCODING, "gzip")
                .build();
    }

    /** @throws RestClientException on any failure, including HTTP 429 */
    JsonNode get(String path) {
        return restClient.get().uri(path).exchange((request, response) -> {
            if (!response.getStatusCode().is2xxSuccessful()) {
                throw new RestClientException("Digitraffic answered " + response.getStatusCode() + " for " + path);
            }
            // The JDK client does not unpack gzip by itself
            boolean gzip = "gzip".equalsIgnoreCase(response.getHeaders().getFirst(HttpHeaders.CONTENT_ENCODING));
            try (var body = gzip ? new GZIPInputStream(response.getBody()) : response.getBody()) {
                return json.readTree(body);
            }
        });
    }
}
