package com.damianp.hookstream.api;

import com.damianp.hookstream.api.dto.DeliveryAttemptResponse;
import com.damianp.hookstream.api.dto.DeliveryResponse;
import com.damianp.hookstream.api.dto.PageResponse;
import com.damianp.hookstream.domain.DeliveryStatus;
import com.damianp.hookstream.service.DeliveryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/v1/deliveries")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @GetMapping
    public PageResponse<DeliveryResponse> search(@RequestParam(required = false) DeliveryStatus status,
                                                 @RequestParam(required = false) UUID endpointId,
                                                 @RequestParam(defaultValue = "0") @Min(0) int page,
                                                 @RequestParam(defaultValue = "20") @Min(1) @Max(200) int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(deliveryService.search(status, endpointId, pageable), DeliveryResponse::from);
    }

    @GetMapping("/{id}")
    public DeliveryResponse get(@PathVariable UUID id) {
        return DeliveryResponse.from(deliveryService.get(id));
    }

    @GetMapping("/{id}/attempts")
    public List<DeliveryAttemptResponse> attempts(@PathVariable UUID id) {
        return deliveryService.attempts(id).stream().map(DeliveryAttemptResponse::from).toList();
    }

    @Operation(
            summary = "Replay a delivery",
            description = "Manual replay is allowed only for deliveries in a terminal state: DELIVERED, FAILED or "
                    + "DEAD_LETTERED. Deliveries still in flight (PENDING or RETRY_SCHEDULED) are rejected with 409. "
                    + "A PENDING delivery that stays untouched longer than hookstream.recovery.pending-stale-after "
                    + "is re-enqueued automatically by the scheduler, so it does not need a manual replay.")
    @ApiResponse(responseCode = "202", description = "Delivery reset to PENDING and queued again")
    @ApiResponse(responseCode = "409", description = "Delivery is PENDING or RETRY_SCHEDULED")
    @ApiResponse(responseCode = "404", description = "Delivery not found")
    @PostMapping("/{id}/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DeliveryResponse replay(@PathVariable UUID id) {
        return DeliveryResponse.from(deliveryService.replay(id));
    }

    @PostMapping("/dead-letters/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, List<UUID>> replayDeadLetters(@RequestParam(defaultValue = "100") @Min(1) @Max(1000) int limit) {
        return Map.of("replayed", deliveryService.replayDeadLetters(limit));
    }
}
