package com.healthmonitor.check;

import com.healthmonitor.common.BadRequestException;
import com.healthmonitor.config.AppProperties;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * SSRF protection. Users choose which URLs the server calls, so without this check anyone could
 * make the server probe localhost, the cloud metadata endpoint (169.254.169.254) or a private network.
 * Every resolved address of the host must be public.
 */
@Component
public class UrlSafetyValidator {

    private final boolean allowPrivateTargets;

    @Autowired
    public UrlSafetyValidator(AppProperties properties) {
        this(properties.monitor().allowPrivateTargets());
    }

    public UrlSafetyValidator(boolean allowPrivateTargets) {
        this.allowPrivateTargets = allowPrivateTargets;
    }

    public URI validate(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BadRequestException("URL is required");
        }
        URI uri;
        try {
            uri = new URI(raw.trim());
        } catch (URISyntaxException ex) {
            throw new BadRequestException("Not a valid URL");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new BadRequestException("URL must start with http:// or https://");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new BadRequestException("URL must include a host name");
        }
        if (uri.getUserInfo() != null) {
            throw new BadRequestException("Credentials inside the URL are not allowed");
        }
        if (!allowPrivateTargets) {
            InetAddress[] addresses;
            try {
                addresses = InetAddress.getAllByName(uri.getHost());
            } catch (UnknownHostException ex) {
                throw new BadRequestException("Host '" + uri.getHost() + "' could not be resolved");
            }
            for (InetAddress address : addresses) {
                if (!isPublic(address)) {
                    throw new BadRequestException("URL points to a private or local network address");
                }
            }
        }
        return uri;
    }

    static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] b = address.getAddress();
        if (address instanceof Inet6Address) {
            return (b[0] & 0xFE) != 0xFC; // fc00::/7 unique local addresses
        }
        int first = b[0] & 0xFF;
        int second = b[1] & 0xFF;
        boolean thisNetwork = first == 0;                                  // 0.0.0.0/8
        boolean carrierNat = first == 100 && second >= 64 && second < 128; // 100.64.0.0/10
        boolean benchmarking = first == 198 && (second == 18 || second == 19);
        return !(thisNetwork || carrierNat || benchmarking || first >= 240);
    }
}
