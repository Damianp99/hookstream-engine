package com.damianp.hookstream.retry;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.messaging.DeliveryJobPublisher;
import com.damianp.hookstream.repository.DeliveryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RetrySchedulerRecoveryTest {

    private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");

    private final DeliveryRepository repository = mock(DeliveryRepository.class);
    private final DeliveryJobPublisher publisher = mock(DeliveryJobPublisher.class);
    private RetryScheduler scheduler;

    @BeforeEach
    void setUp() {
        RetryProperties properties = new RetryProperties(6, Duration.ofSeconds(10), 2.0, Duration.ofHours(1), 0.2, 100);
        scheduler = new RetryScheduler(repository, publisher, properties, Clock.fixed(NOW, ZoneOffset.UTC),
                Duration.ofMinutes(5));
        when(repository.findDueRetries(any(), any())).thenReturn(List.of());
    }

    @Test
    void requeuesPendingDeliveryOlderThanThreshold() {
        Delivery stale = new Delivery(UUID.randomUUID(), UUID.randomUUID(), NOW.minus(Duration.ofMinutes(10)));
        when(repository.findStalePending(eq(NOW.minus(Duration.ofMinutes(5))), any(Pageable.class)))
                .thenReturn(List.of(stale));

        scheduler.enqueueDueRetries();

        verify(repository).save(stale);
        verify(publisher).publish(stale.getId());
        assertThat(stale.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void queriesWithCutoffAtThresholdBeforeNow() {
        when(repository.findStalePending(any(), any())).thenReturn(List.of());

        scheduler.enqueueDueRetries();

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(repository).findStalePending(cutoff.capture(), any(Pageable.class));
        assertThat(cutoff.getValue()).isEqualTo(NOW.minus(Duration.ofMinutes(5)));
        verify(publisher, never()).publish(any());
    }

    @Test
    void skipsDeliveryUpdatedConcurrently() {
        Delivery stale = new Delivery(UUID.randomUUID(), UUID.randomUUID(), NOW.minus(Duration.ofMinutes(10)));
        Delivery other = new Delivery(UUID.randomUUID(), UUID.randomUUID(), NOW.minus(Duration.ofMinutes(10)));
        when(repository.findStalePending(any(), any())).thenReturn(List.of(stale, other));
        doThrow(new ObjectOptimisticLockingFailureException(Delivery.class, stale.getId()))
                .when(repository).save(stale);

        scheduler.enqueueDueRetries();

        verify(publisher, never()).publish(stale.getId());
        verify(publisher).publish(other.getId());
    }
}
