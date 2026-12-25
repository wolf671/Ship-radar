package com.shipradar.system.infrastructure;

import com.shipradar.system.application.MlHealthPort;
import java.net.http.HttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
class MlHealthClient implements MlHealthPort {

    private static final Logger log = LoggerFactory.getLogger(MlHealthClient.class);

    private final RestClient restClient;

    MlHealthClient(RestClient.Builder builder, MlProperties properties) {
        // HTTP/1.1 because uvicorn does not support the h2c upgrade the JDK client tries by default
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.healthTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.healthTimeout());
        this.restClient = builder
                .baseUrl(properties.baseUrl().toString())
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public boolean isAvailable() {
        try {
            MlHealth health = restClient.get().uri("/health").retrieve().body(MlHealth.class);
            return health != null && "ok".equals(health.status());
        } catch (RestClientException e) {
            log.warn("ml health check failed: {}", e.getMessage());
            return false;
        }
    }

    private record MlHealth(String status) {
    }
}
