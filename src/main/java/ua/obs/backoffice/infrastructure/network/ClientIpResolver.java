package ua.obs.backoffice.infrastructure.network;

import jakarta.servlet.http.HttpServletRequest;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

import ua.obs.backoffice.infrastructure.config.NetworkProperties;
import ua.obs.backoffice.infrastructure.exception.InvalidClientIpException;

/**
 * Resolves the peer without DNS. Forwarding headers are considered only when the
 * direct socket peer is trusted. A trusted proxy must append its observed peer
 * to X-Forwarded-For; walking from the right stops at the first untrusted hop.
 * Forwarded and X-Real-IP are never interpreted.
 */
public final class ClientIpResolver {
    static final int MAX_HEADER_LENGTH = 8_192;
    static final int MAX_FORWARDED_HOPS = 32;
    private final List<IpCidr> trustedProxies;

    public ClientIpResolver(NetworkProperties properties) {
        trustedProxies = properties.trustedProxyCidrs().stream().map(IpCidr::parse).toList();
    }

    public String resolve(HttpServletRequest request) {
        NumericIp current = NumericIp.parse(request.getRemoteAddr());
        if (!isTrusted(current)) {
            return current.canonical();
        }
        List<NumericIp> forwarded = readForwardedChain(request);
        for (int i = forwarded.size() - 1; i >= 0 && isTrusted(current); i--) {
            current = forwarded.get(i);
        }
        return current.canonical();
    }

    private boolean isTrusted(NumericIp address) {
        return trustedProxies.stream().anyMatch(cidr -> cidr.contains(address));
    }

    private static List<NumericIp> readForwardedChain(HttpServletRequest request) {
        Enumeration<String> headers = request.getHeaders("X-Forwarded-For");
        List<NumericIp> parsed = new ArrayList<>();
        int totalLength = 0;
        while (headers != null && headers.hasMoreElements()) {
            String header = headers.nextElement();
            if (header == null || header.length() > MAX_HEADER_LENGTH - totalLength) {
                throw new InvalidClientIpException("Forwarded IP chain is too large");
            }
            totalLength += header.length();
            String[] addresses = header.split(",", -1);
            for (String address : addresses) {
                if (parsed.size() >= MAX_FORWARDED_HOPS) {
                    throw new InvalidClientIpException("Too many forwarded IP hops");
                }
                parsed.add(NumericIp.parse(address.trim()));
            }
        }
        if (parsed.isEmpty()) {
            throw new InvalidClientIpException("Trusted proxy must provide X-Forwarded-For");
        }
        return parsed;
    }
}
