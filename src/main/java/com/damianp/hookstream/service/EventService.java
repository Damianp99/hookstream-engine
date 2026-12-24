package com.damianp.hookstream.service;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.domain.Event;
import com.damianp.hookstream.domain.WebhookEndpoint;
import com.damianp.hookstream.exception.NotFoundException;
import com.damianp.hookstream.repository.DeliveryRepository;
import com.damianp.hookstream.repository.EventRepository;
import com.damianp.hookstream.repository.WebhookEndpointRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class EventService {

    private final EventRepository eventRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final DeliveryRepository deliveryRepository;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    public EventService(EventRepository eventRepository, WebhookEndpointRepository endpointRepository,
                        DeliveryRepository deliveryRepository, ApplicationEventPublisher publisher, Clock clock) {
        this.eventRepository = eventRepository;
        this.endpointRepository = endpointRepository;
        this.deliveryRepository = deliveryRepository;
        this.publisher = publisher;
        this.clock = clock;
    }

    public record IngestResult(Event event, List<Delivery> deliveries, boolean duplicate) {
    }

    @Transactional
    public IngestResult ingest(String type, String payload, String idempotencyKey) {
        if (idempotencyKey != null) {
            Optional<Event> existing = eventRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                Event event = existing.get();
                return new IngestResult(event, deliveryRepository.findByEventId(event.getId()), true);
            }
        }

        Instant now = clock.instant();
        Event event = eventRepository.save(new Event(type, payload, idempotencyKey, now));

        List<Delivery> deliveries = endpointRepository.findByActiveTrue().stream()
                .filter(endpoint -> endpoint.subscribesTo(type))
                .map(WebhookEndpoint::getId)
                .map(endpointId -> new Delivery(event.getId(), endpointId, now))
                .toList();
        deliveryRepository.saveAll(deliveries);

        if (!deliveries.isEmpty()) {
            publisher.publishEvent(new DeliveriesCreated(event.getId(),
                    deliveries.stream().map(Delivery::getId).toList()));
        }
        return new IngestResult(event, deliveries, false);
    }

    @Transactional(readOnly = true)
    public Event get(UUID id) {
        return eventRepository.findById(id).orElseThrow(() -> new NotFoundException("Event", id));
    }
}
