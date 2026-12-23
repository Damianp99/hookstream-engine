package com.damianp.hookstream.api.dto;

import com.damianp.hookstream.domain.WebhookEndpoint;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record EndpointResponse(
        UUID id,
        String url,
        Set<String> eventTypes,
        boolean active,
        String description,
        String secret,
        Instant createdAt,
        Instant updatedAt
) {

    public static EndpointResponse withSecret(WebhookEndpoint e) {
        return of(e, e.getSecret());
    }

    public static EndpointResponse masked(WebhookEndpoint e) {
        String s = e.getSecret();
        return of(e, s.substring(0, Math.min(10, s.length())) + "...");
    }

    private static EndpointResponse of(WebhookEndpoint e, String secret) {
        return new EndpointResponse(e.getId(), e.getUrl(), e.getEventTypes(), e.isActive(),
                e.getDescription(), secret, e.getCreatedAt(), e.getUpdatedAt());
    }
}
