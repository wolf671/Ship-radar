package com.shipradar.system.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Secrets from .env. Each one is optional and switches its feature off when it is empty.
 *
 * @param token for the endpoints below /api/v1/admin
 * @param mlReaderPassword for the training scripts, see {@code ml_reader} in the migrations
 * @param biReaderPassword for Power BI and Metabase, see {@code bi_reader} in the migrations
 */
@ConfigurationProperties("shipradar.admin")
public record AdminProperties(@DefaultValue("") String token, @DefaultValue("") String mlReaderPassword,
        @DefaultValue("") String biReaderPassword) {

    /** Keeps the secrets out of logs. */
    @Override
    public String toString() {
        return "AdminProperties[hidden]";
    }
}
