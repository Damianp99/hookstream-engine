package com.damianp.hookstream.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookEndpointTest {

    private static final Instant NOW = Instant.parse("2026-12-24T18:00:00Z");

    @Test
    void matchesSubscribedTypesOnly() {
        WebhookEndpoint endpoint = new WebhookEndpoint("https://example.com/hook", "whsec_x",
                Set.of("order.paid", " order.refunded "), null, NOW);

        assertThat(endpoint.subscribesTo("order.paid")).isTrue();
        assertThat(endpoint.subscribesTo("order.refunded")).isTrue();
        assertThat(endpoint.subscribesTo("customer.created")).isFalse();
    }

    @Test
    void wildcardMatchesEverything() {
        WebhookEndpoint endpoint = new WebhookEndpoint("https://example.com/hook", "whsec_x", Set.of("*"), null, NOW);

        assertThat(endpoint.subscribesTo("anything.happened")).isTrue();
    }

    @Test
    void inactiveEndpointMatchesNothing() {
        WebhookEndpoint endpoint = new WebhookEndpoint("https://example.com/hook", "whsec_x", Set.of("*"), null, NOW);
        endpoint.update("https://example.com/hook", Set.of("*"), false, null, NOW);

        assertThat(endpoint.subscribesTo("order.paid")).isFalse();
    }

    @Test
    void replayResetsAttemptsButKeepsHistoryFields() {
        Delivery delivery = new Delivery(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), NOW);
        delivery.registerAttempt(NOW);
        delivery.markDeadLettered(500, "HTTP 500", NOW);

        delivery.resetForReplay(NOW.plusSeconds(60));

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(delivery.getAttemptCount()).isZero();
        assertThat(delivery.getLastStatusCode()).isEqualTo(500);
    }
}
