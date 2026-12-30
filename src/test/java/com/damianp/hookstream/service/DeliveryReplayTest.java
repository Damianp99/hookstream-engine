package com.damianp.hookstream.service;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.domain.DeliveryStatus;
import com.damianp.hookstream.exception.InvalidStateException;
import com.damianp.hookstream.messaging.DeliveryJobPublisher;
import com.damianp.hookstream.repository.DeliveryAttemptRepository;
import com.damianp.hookstream.repository.DeliveryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeliveryReplayTest {

    private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");

    private final DeliveryRepository repository = mock(DeliveryRepository.class);
    private final DeliveryService service = new DeliveryService(repository, mock(DeliveryAttemptRepository.class),
            mock(DeliveryJobPublisher.class), Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void startSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void stopSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private Delivery delivery(DeliveryStatus status) {
        Delivery delivery = new Delivery(UUID.randomUUID(), UUID.randomUUID(), NOW.minusSeconds(60));
        ReflectionTestUtils.setField(delivery, "status", status);
        when(repository.findById(delivery.getId())).thenReturn(Optional.of(delivery));
        return delivery;
    }

    @Test
    void rejectsReplayOfPendingDelivery() {
        Delivery pending = delivery(DeliveryStatus.PENDING);
        assertThatThrownBy(() -> service.replay(pending.getId()))
                .isInstanceOf(InvalidStateException.class)
                .hasMessageContaining("PENDING");
    }

    @Test
    void rejectsReplayOfRetryScheduledDelivery() {
        Delivery retrying = delivery(DeliveryStatus.RETRY_SCHEDULED);
        assertThatThrownBy(() -> service.replay(retrying.getId()))
                .isInstanceOf(InvalidStateException.class)
                .hasMessageContaining("RETRY_SCHEDULED");
    }

    @Test
    void replaysDeadLetteredDelivery() {
        Delivery dead = delivery(DeliveryStatus.DEAD_LETTERED);
        Delivery replayed = service.replay(dead.getId());
        assertThat(replayed.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(replayed.getAttemptCount()).isZero();
    }

    @Test
    void replaysDeliveredDelivery() {
        Delivery delivered = delivery(DeliveryStatus.DELIVERED);
        assertThat(service.replay(delivered.getId()).getStatus()).isEqualTo(DeliveryStatus.PENDING);
    }
}
