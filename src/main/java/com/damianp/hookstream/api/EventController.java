package com.damianp.hookstream.api;

import com.damianp.hookstream.api.dto.EventResponse;
import com.damianp.hookstream.api.dto.PublishEventRequest;
import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.service.EventService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping
    public ResponseEntity<EventResponse> publish(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PublishEventRequest request) {
        EventService.IngestResult result = eventService.ingest(request.type(), request.data().toString(), idempotencyKey);
        EventResponse body = new EventResponse(
                result.event().getId(),
                result.event().getType(),
                result.event().getCreatedAt(),
                result.deliveries().stream().map(Delivery::getId).toList(),
                result.duplicate());
        return ResponseEntity.status(result.duplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED).body(body);
    }
}
