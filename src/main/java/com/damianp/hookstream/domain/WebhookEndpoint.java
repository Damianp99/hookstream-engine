package com.damianp.hookstream.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "webhook_endpoints")
public class WebhookEndpoint {

    public static final String WILDCARD = "*";

    @Id
    private UUID id;

    @Column(nullable = false, length = 2048)
    private String url;

    @Column(nullable = false, length = 128)
    private String secret;

    @Column(name = "event_types", nullable = false, length = 1024)
    private String eventTypes;

    @Column(nullable = false)
    private boolean active;

    private String description;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected WebhookEndpoint() {
    }

    public WebhookEndpoint(String url, String secret, Set<String> eventTypes, String description, Instant now) {
        this.id = UUID.randomUUID();
        this.url = url;
        this.secret = secret;
        this.eventTypes = join(eventTypes);
        this.description = description;
        this.active = true;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public boolean subscribesTo(String eventType) {
        if (!active) {
            return false;
        }
        Set<String> types = getEventTypes();
        return types.contains(WILDCARD) || types.contains(eventType);
    }

    public void rotateSecret(String newSecret, Instant now) {
        this.secret = newSecret;
        this.updatedAt = now;
    }

    public void update(String url, Set<String> eventTypes, boolean active, String description, Instant now) {
        this.url = url;
        this.eventTypes = join(eventTypes);
        this.active = active;
        this.description = description;
        this.updatedAt = now;
    }

    private static String join(Set<String> types) {
        return types.stream().map(String::trim).filter(s -> !s.isEmpty()).sorted().collect(Collectors.joining(","));
    }

    public Set<String> getEventTypes() {
        return Arrays.stream(eventTypes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public UUID getId() { return id; }
    public String getUrl() { return url; }
    public String getSecret() { return secret; }
    public boolean isActive() { return active; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public long getVersion() { return version; }
}
