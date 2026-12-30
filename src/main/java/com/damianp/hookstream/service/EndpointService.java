package com.damianp.hookstream.service;

import com.damianp.hookstream.domain.WebhookEndpoint;
import com.damianp.hookstream.exception.NotFoundException;
import com.damianp.hookstream.repository.WebhookEndpointRepository;
import com.damianp.hookstream.security.WebhookTargetPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class EndpointService {

    private final WebhookEndpointRepository repository;
    private final SecretGenerator secretGenerator;
    private final Clock clock;
    private final WebhookTargetPolicy targetPolicy;

    public EndpointService(WebhookEndpointRepository repository, SecretGenerator secretGenerator, Clock clock,
                           WebhookTargetPolicy targetPolicy) {
        this.repository = repository;
        this.secretGenerator = secretGenerator;
        this.clock = clock;
        this.targetPolicy = targetPolicy;
    }

    @Transactional
    public WebhookEndpoint register(String url, Set<String> eventTypes, String description) {
        targetPolicy.validate(url);
        WebhookEndpoint endpoint = new WebhookEndpoint(url, secretGenerator.newSecret(), eventTypes, description, clock.instant());
        return repository.save(endpoint);
    }

    @Transactional
    public WebhookEndpoint update(UUID id, String url, Set<String> eventTypes, boolean active, String description) {
        WebhookEndpoint endpoint = get(id);
        targetPolicy.validate(url);
        endpoint.update(url, eventTypes, active, description, clock.instant());
        return endpoint;
    }

    @Transactional
    public WebhookEndpoint rotateSecret(UUID id) {
        WebhookEndpoint endpoint = get(id);
        endpoint.rotateSecret(secretGenerator.newSecret(), clock.instant());
        return endpoint;
    }

    @Transactional(readOnly = true)
    public WebhookEndpoint get(UUID id) {
        return repository.findById(id).orElseThrow(() -> new NotFoundException("Endpoint", id));
    }

    @Transactional(readOnly = true)
    public List<WebhookEndpoint> list() {
        return repository.findAll();
    }
}
