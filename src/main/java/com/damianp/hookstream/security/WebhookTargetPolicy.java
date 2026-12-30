package com.damianp.hookstream.security;

import com.damianp.hookstream.config.HookstreamProperties;
import com.damianp.hookstream.exception.InvalidEndpointUrlException;
import org.springframework.stereotype.Component;

import java.net.IDN;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;

/**
 * Validates webhook URLs and blocks targets that point inside the local network (SSRF).
 * The address check runs on registration, on update and again before every delivery attempt,
 * because DNS answers can change between those moments.
 */
@Component
public class WebhookTargetPolicy {

    private static final Set<String> BLOCKED_HOSTS = Set.of(
            "localhost",
            "metadata",
            "metadata.google.internal",
            "metadata.goog",
            "instance-data"
    );

    private final boolean allowHttp;
    private final boolean allowPrivateTargets;
    private final HostResolver resolver;

    @org.springframework.beans.factory.annotation.Autowired
    public WebhookTargetPolicy(HookstreamProperties properties) {
        this(properties, InetAddress::getAllByName);
    }

    WebhookTargetPolicy(HookstreamProperties properties, HostResolver resolver) {
        HookstreamProperties.Http http = properties.http();
        this.allowHttp = http != null && Boolean.TRUE.equals(http.allowHttp());
        this.allowPrivateTargets = http != null && Boolean.TRUE.equals(http.allowPrivateTargets());
        this.resolver = resolver;
    }

    /** Checks syntax, scheme and resolved addresses. Used when an endpoint is registered or updated. */
    public URI validate(String rawUrl) {
        URI uri = parse(rawUrl);
        checkResolvedAddresses(uri.getHost());
        return uri;
    }

    /** Checks the stored URL again right before a delivery attempt. */
    public URI validateForDelivery(String rawUrl) {
        return validate(rawUrl);
    }

    private URI parse(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new InvalidEndpointUrlException("Endpoint URL is required");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.chars().anyMatch(Character::isWhitespace)) {
            throw new InvalidEndpointUrlException("Endpoint URL must not contain whitespace");
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            throw new InvalidEndpointUrlException("Endpoint URL is not a valid URI");
        }
        if (!uri.isAbsolute() || uri.isOpaque()) {
            throw new InvalidEndpointUrlException("Endpoint URL must be an absolute http or https URL");
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) {
            throw new InvalidEndpointUrlException("Endpoint URL must use https");
        }
        if (scheme.equals("http") && !allowHttp) {
            throw new InvalidEndpointUrlException("Endpoint URL must use https");
        }
        if (uri.getRawUserInfo() != null) {
            throw new InvalidEndpointUrlException("Endpoint URL must not include user info");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new InvalidEndpointUrlException("Endpoint URL must include a valid host");
        }
        int port = uri.getPort();
        if (port == 0 || port > 65535) {
            throw new InvalidEndpointUrlException("Endpoint URL has an invalid port");
        }
        if (!allowPrivateTargets && isBlockedHostName(host)) {
            throw new InvalidEndpointUrlException("Endpoint URL points to a blocked host");
        }
        return uri;
    }

    private void checkResolvedAddresses(String host) {
        String lookupHost = stripBrackets(host);
        InetAddress[] addresses;
        try {
            addresses = resolver.resolve(lookupHost);
        } catch (UnknownHostException ex) {
            throw InvalidEndpointUrlException.unresolved("Endpoint host cannot be resolved");
        }
        if (addresses == null || addresses.length == 0) {
            throw InvalidEndpointUrlException.unresolved("Endpoint host cannot be resolved");
        }
        if (allowPrivateTargets) {
            return;
        }
        for (InetAddress address : addresses) {
            if (isBlocked(address)) {
                throw new InvalidEndpointUrlException("Endpoint URL resolves to a blocked address");
            }
        }
    }

    static boolean isBlockedHostName(String host) {
        String normalized = stripBrackets(host).toLowerCase(Locale.ROOT);
        if (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        try {
            normalized = IDN.toUnicode(normalized).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException ignored) {
            // keep the raw name
        }
        return BLOCKED_HOSTS.contains(normalized)
                || normalized.endsWith(".localhost")
                || normalized.endsWith(".local")
                || normalized.endsWith(".internal");
    }

    static boolean isBlocked(InetAddress address) {
        InetAddress target = unwrapIpv4(address);
        if (target.isAnyLocalAddress()
                || target.isLoopbackAddress()
                || target.isLinkLocalAddress()
                || target.isSiteLocalAddress()
                || target.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = target.getAddress();
        if (target instanceof Inet4Address) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            // 100.64.0.0/10 carrier-grade NAT
            if (first == 100 && (second & 0xc0) == 64) {
                return true;
            }
            // 0.0.0.0/8
            if (first == 0) {
                return true;
            }
            // 192.0.0.0/24 IETF protocol assignments
            if (first == 192 && second == 0 && (bytes[2] & 0xff) == 0) {
                return true;
            }
            // 198.18.0.0/15 benchmarking
            if (first == 198 && (second == 18 || second == 19)) {
                return true;
            }
            // 240.0.0.0/4 reserved, includes 255.255.255.255
            return first >= 240;
        }
        if (target instanceof Inet6Address) {
            // fc00::/7 unique local
            if ((bytes[0] & 0xfe) == 0xfc) {
                return true;
            }
            // 64:ff9b::/96 NAT64 can embed a blocked IPv4 address
            if (isNat64(bytes)) {
                try {
                    byte[] v4 = new byte[] {bytes[12], bytes[13], bytes[14], bytes[15]};
                    return isBlocked(InetAddress.getByAddress(v4));
                } catch (UnknownHostException ex) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isNat64(byte[] b) {
        return b.length == 16
                && (b[0] & 0xff) == 0x00 && (b[1] & 0xff) == 0x64
                && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b
                && b[4] == 0 && b[5] == 0 && b[6] == 0 && b[7] == 0
                && b[8] == 0 && b[9] == 0 && b[10] == 0 && b[11] == 0;
    }

    /** Maps IPv4-mapped (::ffff:a.b.c.d) and IPv4-compatible (::a.b.c.d) addresses to IPv4. */
    private static InetAddress unwrapIpv4(InetAddress address) {
        if (!(address instanceof Inet6Address)) {
            return address;
        }
        byte[] b = address.getAddress();
        boolean prefixZero = true;
        for (int i = 0; i < 10; i++) {
            prefixZero &= b[i] == 0;
        }
        boolean mapped = prefixZero && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff;
        boolean compatible = prefixZero && b[10] == 0 && b[11] == 0
                && !(b[12] == 0 && b[13] == 0 && b[14] == 0 && (b[15] == 0 || b[15] == 1));
        if (!mapped && !compatible) {
            return address;
        }
        try {
            return InetAddress.getByAddress(new byte[] {b[12], b[13], b[14], b[15]});
        } catch (UnknownHostException ex) {
            return address;
        }
    }

    private static String stripBrackets(String host) {
        if (host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    @FunctionalInterface
    interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }
}
