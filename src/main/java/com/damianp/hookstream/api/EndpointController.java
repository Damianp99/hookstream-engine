package com.damianp.hookstream.api;

import com.damianp.hookstream.api.dto.EndpointResponse;
import com.damianp.hookstream.api.dto.RegisterEndpointRequest;
import com.damianp.hookstream.api.dto.UpdateEndpointRequest;
import com.damianp.hookstream.service.EndpointService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/endpoints")
public class EndpointController {

    private final EndpointService endpointService;

    public EndpointController(EndpointService endpointService) {
        this.endpointService = endpointService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EndpointResponse register(@Valid @RequestBody RegisterEndpointRequest request) {
        return EndpointResponse.withSecret(
                endpointService.register(request.url(), request.eventTypes(), request.description()));
    }

    @GetMapping
    public List<EndpointResponse> list() {
        return endpointService.list().stream().map(EndpointResponse::masked).toList();
    }

    @GetMapping("/{id}")
    public EndpointResponse get(@PathVariable UUID id) {
        return EndpointResponse.masked(endpointService.get(id));
    }

    @PutMapping("/{id}")
    public EndpointResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateEndpointRequest request) {
        return EndpointResponse.masked(endpointService.update(
                id, request.url(), request.eventTypes(), request.active(), request.description()));
    }

    @PostMapping("/{id}/rotate-secret")
    public EndpointResponse rotateSecret(@PathVariable UUID id) {
        return EndpointResponse.withSecret(endpointService.rotateSecret(id));
    }
}
