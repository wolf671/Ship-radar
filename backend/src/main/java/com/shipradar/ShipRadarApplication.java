package com.shipradar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ShipRadarApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShipRadarApplication.class, args);
    }
}
