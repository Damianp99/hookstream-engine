package com.damianp.hookstream.service;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.domain.DeliveryAttempt;
import com.damianp.hookstream.domain.DeliveryStatus;
import com.damianp.hookstream.exception.InvalidStateException;
import com.damianp.hookstream.exception.NotFoundException;
import com.damianp.hookstream.messaging.DeliveryJobPublisher;
import com.damianp.hookstream.repository.DeliveryAttemptRepository;
import com.damianp.hookstream.repository.DeliveryRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class DeliveryService {

    private final DeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository attemptRepository;
    private final DeliveryJobPublisher jobPublisher;
    private final Clock clock;

    public DeliveryService(DeliveryRepository deliveryRepository, DeliveryAttemptRepository attemptRepository,
                           DeliveryJobPublisher jobPublisher, Clock clock) {
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.jobPublisher = jobPublisher;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<Delivery> search(DeliveryStatus status, UUID endpointId, Pageable pageable) {
        if (status != null) {
            return deliveryRepository.findByStatus(status, pageable);
        }
        if (endpointId != null) {
            return deliveryRepository.findByEndpointId(endpointId, pageable);
        }
        return deliveryRepository.findAll(pageable);
    }

    @Transactional(readOnly = true)
    public Delivery get(UUID id) {
        return deliveryRepository.findById(id).orElseThrow(() -> new NotFoundException("Delivery", id));
    }

    @Transactional(readOnly = true)
    public List<DeliveryAttempt> attempts(UUID deliveryId) {
        get(deliveryId);
        return attemptRepository.findByDeliveryIdOrderByAttemptNumberAsc(deliveryId);
    }

    /**
     * Replays a delivery that reached a terminal state (DELIVERED, FAILED or DEAD_LETTERED).
     * In-flight deliveries (PENDING or RETRY_SCHEDULED) are rejected with 409 so the same attempt
     * is never sent twice in parallel. A PENDING delivery stuck for longer than the recovery
     * threshold is re-enqueued automatically by RetryScheduler.
     */
    @Transactional
    public Delivery replay(UUID id) {
        Delivery delivery = get(id);
        if (!delivery.isTerminal()) {
            throw new InvalidStateException("Delivery " + id + " is " + delivery.getStatus() + " and cannot be replayed");
        }
        delivery.resetForReplay(clock.instant());
        enqueueAfterCommit(delivery.getId());
        return delivery;
    }

    @Transactional
    public List<UUID> replayDeadLetters(int limit) {
        Instant now = clock.instant();
        List<Delivery> parked = deliveryRepository
                .findByStatus(DeliveryStatus.DEAD_LETTERED, PageRequest.of(0, limit))
                .getContent();
        parked.forEach(d -> {
            d.resetForReplay(now);
            enqueueAfterCommit(d.getId());
        });
        return parked.stream().map(Delivery::getId).toList();
    }

    private void enqueueAfterCommit(UUID deliveryId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                jobPublisher.publish(deliveryId);
            }
        });
    }
}
