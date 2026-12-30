package com.damianp.hookstream.security;

import com.damianp.hookstream.config.HookstreamProperties;
import com.damianp.hookstream.exception.InvalidEndpointUrlException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookTargetPolicyTest {

    private final Map<String, String[]> dns = new HashMap<>();

    private WebhookTargetPolicy policy(boolean allowHttp, boolean allowPrivate) {
        HookstreamProperties properties = new HookstreamProperties(null,
                new HookstreamProperties.Http(Duration.ofSeconds(3), Duration.ofSeconds(10), allowHttp, allowPrivate));
        return new WebhookTargetPolicy(properties, host -> {
            String[] mapped = dns.get(host.toLowerCase());
            if (mapped != null) {
                InetAddress[] result = new InetAddress[mapped.length];
                for (int i = 0; i < mapped.length; i++) {
                    result[i] = InetAddress.getByName(mapped[i]);
                }
                return result;
            }
            if (host.endsWith(".test") || host.endsWith(".internal") || host.equals("localhost")) {
                return new InetAddress[] {InetAddress.getByName("127.0.0.1")};
            }
            return InetAddress.getAllByName(host);
        });
    }

    private WebhookTargetPolicy production() {
        return policy(false, false);
    }

    @Test
    void acceptsPublicHttpsTarget() {
        dns.put("hooks.example.test", new String[] {"8.8.8.8"});
        assertThat(production().validate("https://hooks.example.test/hookstream").getHost())
                .isEqualTo("hooks.example.test");
    }

    @Test
    void acceptsPublicIpLiteral() {
        assertThatCode(() -> production().validate("https://1.1.1.1/hook")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://127.0.0.1/hook",
            "https://127.10.0.9/hook",
            "https://localhost/hook",
            "https://LOCALHOST./hook",
            "https://api.localhost/hook",
            "https://[::1]/hook",
            "https://[::ffff:127.0.0.1]/hook",
            "https://0.0.0.0/hook",
            "https://10.0.0.1/hook",
            "https://172.16.5.4/hook",
            "https://192.168.1.10/hook",
            "https://169.254.169.254/latest/meta-data/",
            "https://[::ffff:169.254.169.254]/",
            "https://[fe80::1]/hook",
            "https://[fd00::1]/hook",
            "https://100.64.0.1/hook",
            "https://[64:ff9b::7f00:1]/hook",
            "https://metadata.google.internal/computeMetadata/v1/",
            "https://[ff02::1]/hook",
            "https://255.255.255.255/hook"
    })
    void rejectsPrivateLoopbackAndMetadataTargets(String url) {
        assertThatThrownBy(() -> production().validate(url))
                .isInstanceOf(InvalidEndpointUrlException.class);
    }

    @Test
    void rejectsHostWhenAnyResolvedAddressIsPrivate() {
        dns.put("rebind.example.test", new String[] {"8.8.8.8", "10.1.2.3"});
        assertThatThrownBy(() -> production().validate("https://rebind.example.test/hook"))
                .isInstanceOf(InvalidEndpointUrlException.class)
                .hasMessageContaining("blocked address");
    }

    @Test
    void deliveryCheckCatchesDnsChangeAfterRegistration() {
        dns.put("hooks.example.test", new String[] {"8.8.8.8"});
        WebhookTargetPolicy policy = production();
        policy.validate("https://hooks.example.test/hook");

        dns.put("hooks.example.test", new String[] {"169.254.169.254"});
        assertThatThrownBy(() -> policy.validateForDelivery("https://hooks.example.test/hook"))
                .isInstanceOf(InvalidEndpointUrlException.class)
                .hasMessageContaining("blocked address");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://hooks.example.test/hook",
            "ftp://hooks.example.test/hook",
            "file:///etc/passwd",
            "https:///no-host",
            "https://user:pass@hooks.example.test/hook",
            "https://hooks.example.test:99999/hook",
            "https://hooks example.test/hook",
            "not a url",
            "   "
    })
    void rejectsMalformedOrDisallowedUrls(String url) {
        dns.put("hooks.example.test", new String[] {"8.8.8.8"});
        assertThatThrownBy(() -> production().validate(url))
                .isInstanceOf(InvalidEndpointUrlException.class);
    }

    @Test
    void rejectsNullUrl() {
        assertThatThrownBy(() -> production().validate(null))
                .isInstanceOf(InvalidEndpointUrlException.class);
    }

    @Test
    void httpIsAllowedOnlyWithDevFlag() {
        dns.put("hooks.example.test", new String[] {"8.8.8.8"});
        assertThatCode(() -> policy(true, false).validate("http://hooks.example.test/hook"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> policy(true, false).validate("http://127.0.0.1/hook"))
                .isInstanceOf(InvalidEndpointUrlException.class);
    }

    @Test
    void privateTargetsAreAllowedOnlyWithDevFlag() {
        assertThatCode(() -> policy(true, true).validate("http://localhost:8080/hook"))
                .doesNotThrowAnyException();
    }

    @Test
    void unresolvedHostIsReportedAsTransient() {
        HookstreamProperties properties = new HookstreamProperties(null,
                new HookstreamProperties.Http(Duration.ofSeconds(3), Duration.ofSeconds(10), false, false));
        WebhookTargetPolicy policy = new WebhookTargetPolicy(properties, host -> {
            throw new UnknownHostException(host);
        });
        assertThatThrownBy(() -> policy.validate("https://missing.example.test/hook"))
                .isInstanceOf(InvalidEndpointUrlException.class)
                .extracting(ex -> ((InvalidEndpointUrlException) ex).isTransientFailure())
                .isEqualTo(true);
    }
}
