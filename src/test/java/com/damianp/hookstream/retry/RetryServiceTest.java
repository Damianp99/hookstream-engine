package com.damianp.hookstream.retry;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.domain.DeliveryStatus;
import com.damianp.hookstream.messaging.DeadLetterPublisher;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class RetryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-24T18:00:00Z");

    private final DeadLetterPublisher deadLetters = mock(DeadLetterPublisher.class);
    private final RetryProperties properties =
            new RetryProperties(3, Duration.ofSeconds(10), 2.0, Duration.ofMinutes(10), 0.0, 100);
    private final RetryService service = new RetryService(properties, deadLetters);

    private Delivery deliveryWithAttempts(int attempts) {
        Delivery delivery = new Delivery(UUID.randomUUID(), UUID.randomUUID(), NOW);
        for (int i = 0; i < attempts; i++) {
            delivery.registerAttempt(NOW);
        }
        return delivery;
    }

    @Test
    void serverErrorSchedulesRetryWithBackoff() {
        Delivery delivery = deliveryWithAttempts(2);

        service.onFailure(delivery, 503, "HTTP 503", NOW);

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.RETRY_SCHEDULED);
        assertThat(delivery.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(20));
        verify(deadLetters, never()).publish(any(), any(), anyInt(), any(), anyString());
    }

    @Test
    void exhaustedAttemptsAreDeadLettered() {
        Delivery delivery = deliveryWithAttempts(3);

        service.onFailure(delivery, 500, "HTTP 500", NOW);

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.DEAD_LETTERED);
        assertThat(delivery.getNextAttemptAt()).isNull();
        verify(deadLetters).publish(eq(delivery.getId()), eq(delivery.getEndpointId()), eq(3), eq(500), eq("HTTP 500"));
    }

    @Test
    void permanentClientErrorIsDeadLetteredImmediately() {
        Delivery delivery = deliveryWithAttempts(1);

        service.onFailure(delivery, 410, "HTTP 410", NOW);

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.DEAD_LETTERED);
    }

    @Test
    void retryableStatusCodes() {
        assertThat(RetryService.isRetryable(null)).isTrue();
        assertThat(RetryService.isRetryable(500)).isTrue();
        assertThat(RetryService.isRetryable(429)).isTrue();
        assertThat(RetryService.isRetryable(408)).isTrue();
        assertThat(RetryService.isRetryable(400)).isFalse();
        assertThat(RetryService.isRetryable(404)).isFalse();
    }
}
