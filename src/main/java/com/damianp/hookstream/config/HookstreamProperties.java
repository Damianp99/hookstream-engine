package com.damianp.hookstream.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "hookstream")
public record HookstreamProperties(Topics topics, Http http) {

    public record Topics(String deliveries, String deadLetter, int partitions) {
    }

    public record Http(Duration connectTimeout, Duration requestTimeout) {
    }
}
