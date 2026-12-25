package com.shipradar.signal.infrastructure;

import com.shipradar.signal.application.SignalProperties;
import com.shipradar.signal.application.SignalSourceException;
import com.shipradar.system.application.SystemProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JSON over HTTP for all sources: timeouts, two retries, a size limit, and no request at all when offline. */
@Component
class SignalHttp {

    private static final int MAX_BYTES = 20_000_000;

    private final RestClient.Builder builder;
    private final JsonMapper json;
    private final Duration timeout;
    private final Duration retryDelay;
    private final boolean offline;
    private final Map<Duration, RestClient> clients = new ConcurrentHashMap<>();

    SignalHttp(RestClient.Builder builder, JsonMapper json, SignalProperties properties, SystemProperties system) {
        this.builder = builder;
        this.json = json;
        this.timeout = properties.timeout();
        this.retryDelay = properties.retryDelay();
        this.offline = system.offline();
    }

    /** @throws SignalSourceException on any failure */
    JsonNode get(URI base, Map<String, ?> parameters) {
        return get(base, parameters, timeout, retryDelay);
    }

    JsonNode get(URI base, Map<String, ?> parameters, Duration timeout, Duration retryDelay) {
        if (offline) {
            throw new IllegalStateException("No external requests in offline mode");
        }
        UriComponentsBuilder uri = UriComponentsBuilder.fromUri(base);
        parameters.keySet().forEach(name -> uri.queryParam(name, "{" + name + "}"));
        URI target = uri.encode().buildAndExpand(parameters).toUri();
        RetryTemplate retry = new RetryTemplate(RetryPolicy.builder()
                .maxRetries(2)
                .delay(retryDelay)
                .multiplier(2)
                .predicate(e -> e instanceof SignalSourceException source && source.temporary())
                .build());
        try {
            return retry.execute(() -> once(target, timeout));
        } catch (RetryException e) {
            throw e.getCause() instanceof SignalSourceException source ? source
                    : new SignalSourceException(target.getHost() + " failed", false);
        }
    }

    private JsonNode once(URI target, Duration timeout) {
        String host = target.getHost();
        byte[] body;
        try {
            body = clients.computeIfAbsent(timeout, this::client).get().uri(target).exchange((request, response) -> {
                HttpStatusCode code = response.getStatusCode();
                if (!code.is2xxSuccessful()) {
                    // 429 is not retried: more requests are the wrong answer to it
                    throw new SignalSourceException(host + " answered " + code.value(), code.is5xxServerError());
                }
                return response.getBody().readNBytes(MAX_BYTES + 1);
            });
        } catch (ResourceAccessException e) {
            throw new SignalSourceException(host + " did not answer in time or could not be reached", true);
        }
        if (body.length > MAX_BYTES) {
            throw new SignalSourceException(host + " sent too much data", false);
        }
        try {
            return json.readTree(body);
        } catch (JacksonException e) {
            throw new SignalSourceException(host + " did not send JSON", false);
        }
    }

    private RestClient client(Duration timeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        return builder.clone().requestFactory(factory)
                .defaultHeader(HttpHeaders.USER_AGENT, "ShipRiskRadar/0.1")
                .build();
    }
}
