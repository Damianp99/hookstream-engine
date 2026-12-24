package com.damianp.hookstream.delivery;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.domain.DeliveryAttempt;
import com.damianp.hookstream.domain.DeliveryStatus;
import com.damianp.hookstream.domain.Event;
import com.damianp.hookstream.domain.WebhookEndpoint;
import com.damianp.hookstream.repository.DeliveryAttemptRepository;
import com.damianp.hookstream.repository.DeliveryRepository;
import com.damianp.hookstream.repository.EventRepository;
import com.damianp.hookstream.repository.WebhookEndpointRepository;
import com.damianp.hookstream.retry.RetryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Executes one delivery attempt. The HTTP call runs outside any database transaction so a slow
 * receiver never holds a connection; the outcome is then written in a short transaction.
 */
@Service
public class DeliveryDispatcher {

    private static final Logger log = LoggerFactory.getLogger(DeliveryDispatcher.class);

    private final DeliveryRepository deliveryRepository;
    private final DeliveryAttemptRepository attemptRepository;
    private final EventRepository eventRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final WebhookHttpClient httpClient;
    private final RetryService retryService;
    private final ApplicationEventPublisher publisher;
    private final TransactionTemplate tx;
    private final Clock clock;

    public DeliveryDispatcher(DeliveryRepository deliveryRepository, DeliveryAttemptRepository attemptRepository,
                              EventRepository eventRepository, WebhookEndpointRepository endpointRepository,
                              WebhookHttpClient httpClient, RetryService retryService, ApplicationEventPublisher publisher,
                              TransactionTemplate tx, Clock clock) {
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.eventRepository = eventRepository;
        this.endpointRepository = endpointRepository;
        this.httpClient = httpClient;
        this.retryService = retryService;
        this.publisher = publisher;
        this.tx = tx;
        this.clock = clock;
    }

    public void dispatch(UUID deliveryId) {
        Delivery delivery = deliveryRepository.findById(deliveryId).orElse(null);
        if (delivery == null || delivery.getStatus() != DeliveryStatus.PENDING) {
            log.debug("Skipping delivery {}: not pending", deliveryId);
            return;
        }
        Event event = eventRepository.findById(delivery.getEventId()).orElseThrow();
        WebhookEndpoint endpoint = endpointRepository.findById(delivery.getEndpointId()).orElseThrow();

        WebhookResponse response = httpClient.send(endpoint, event, delivery.getId());

        tx.executeWithoutResult(status -> {
            Delivery current = deliveryRepository.findById(deliveryId).orElseThrow();
            Instant now = clock.instant();
            int attemptNumber = current.registerAttempt(now);
            attemptRepository.save(new DeliveryAttempt(current.getId(), attemptNumber, response.statusCode(),
                    response.durationMs(), response.successful(), response.error(), now));
            if (response.successful()) {
                current.markDelivered(response.statusCode(), now);
            } else {
                retryService.onFailure(current, response.statusCode(), response.error(), now);
            }
            deliveryRepository.save(current);
            publisher.publishEvent(new DeliveryAttemptRecorded(current.getId(), current.getEndpointId(),
                    response.successful(), response.statusCode(), response.durationMs(), current.getStatus()));
        });
    }
}
