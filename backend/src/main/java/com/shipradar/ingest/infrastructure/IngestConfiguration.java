package com.shipradar.ingest.infrastructure;

import com.shipradar.ingest.domain.DestinationMatcher;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
class IngestConfiguration {

    @Bean
    DestinationMatcher destinationMatcher() throws IOException {
        Properties file = PropertiesLoaderUtils.loadProperties(new ClassPathResource("ingest/destinations.properties"));
        Map<String, List<String>> aliases = file.stringPropertyNames().stream()
                .collect(Collectors.toMap(locode -> locode, locode -> List.of(file.getProperty(locode).split(","))));
        return new DestinationMatcher(aliases);
    }
}
