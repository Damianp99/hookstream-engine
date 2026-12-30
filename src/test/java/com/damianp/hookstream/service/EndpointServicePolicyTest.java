package com.damianp.hookstream.service;

import com.damianp.hookstream.config.HookstreamProperties;
import com.damianp.hookstream.domain.WebhookEndpoint;
import com.damianp.hookstream.exception.InvalidEndpointUrlException;
import com.damianp.hookstream.repository.WebhookEndpointRepository;
import com.damianp.hookstream.security.WebhookTargetPolicy;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EndpointServicePolicyTest {

    private final WebhookEndpointRepository repository = mock(WebhookEndpointRepository.class);
    private final WebhookTargetPolicy policy = new WebhookTargetPolicy(new HookstreamProperties(null,
            new HookstreamProperties.Http(Duration.ofSeconds(3), Duration.ofSeconds(10), false, false)));
    private final EndpointService service = new EndpointService(repository, new SecretGenerator(),
            Clock.systemUTC(), policy);

    @Test
    void registerRejectsPrivateTargetWithoutSaving() {
        assertThatThrownBy(() -> service.register("https://169.254.169.254/latest/meta-data/", Set.of("*"), null))
                .isInstanceOf(InvalidEndpointUrlException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void updateRejectsPrivateTargetAndKeepsPreviousUrl() {
        WebhookEndpoint existing = new WebhookEndpoint("https://1.1.1.1/hook", "secret", Set.of("*"), null, Instant.now());
        when(repository.findById(existing.getId())).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.update(existing.getId(), "https://127.0.0.1/hook", Set.of("*"), true, null))
                .isInstanceOf(InvalidEndpointUrlException.class);
        assertThat(existing.getUrl()).isEqualTo("https://1.1.1.1/hook");
    }

    @Test
    void updateRejectsNullUrl() {
        WebhookEndpoint existing = new WebhookEndpoint("https://1.1.1.1/hook", "secret", Set.of("*"), null, Instant.now());
        when(repository.findById(existing.getId())).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.update(existing.getId(), null, Set.of("*"), true, null))
                .isInstanceOf(InvalidEndpointUrlException.class);
        assertThat(existing.getUrl()).isEqualTo("https://1.1.1.1/hook");
    }

    @Test
    void unknownEndpointStillReturnsNotFoundBeforeUrlCheck() {
        UUID missing = UUID.randomUUID();
        when(repository.findById(missing)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update(missing, "https://127.0.0.1/hook", Set.of("*"), true, null))
                .isInstanceOf(com.damianp.hookstream.exception.NotFoundException.class);
    }
}
