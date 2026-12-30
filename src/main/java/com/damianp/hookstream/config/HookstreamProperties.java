package com.damianp.hookstream.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "hookstream")
public record HookstreamProperties(Topics topics, Http http) {

    public record Topics(String deliveries, String deadLetter, int partitions) {
    }

    /**
     * @param allowHttp           accept http:// endpoint URLs (local development only, default false)
     * @param allowPrivateTargets allow endpoints on loopback, private and link-local addresses
     *                            (local development and tests only, default false)
     */
    public record Http(Duration connectTimeout, Duration requestTimeout, Boolean allowHttp, Boolean allowPrivateTargets) {
    }
}
