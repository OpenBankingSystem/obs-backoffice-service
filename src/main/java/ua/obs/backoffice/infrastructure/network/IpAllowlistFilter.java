package ua.obs.backoffice.infrastructure.network;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.web.filter.OncePerRequestFilter;
import ua.obs.backoffice.infrastructure.config.NetworkProperties;
import ua.obs.backoffice.infrastructure.exception.InvalidClientIpException;

/**
 * Register in the security chain only, before SecurityContextHolderFilter.
 */
public final class IpAllowlistFilter extends OncePerRequestFilter {
    public static final String CLIENT_IP = IpAllowlistFilter.class.getName() + ".CLIENT_IP";
    private final ClientIpResolver resolver;
    private final List<IpCidr> allowedCidrs;

    public IpAllowlistFilter(NetworkProperties properties, ClientIpResolver resolver) {
        this.resolver = resolver;
        allowedCidrs = properties.allowedCidrs().stream().map(IpCidr::parse).toList();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String clientIp;
        try {
            clientIp = resolver.resolve(request);
            NumericIp address = NumericIp.parse(clientIp);
            if (allowedCidrs.stream().noneMatch(cidr -> cidr.contains(address))) {
                deny(response);
                return;
            }
        } catch (InvalidClientIpException exception) {
            deny(response);
            return;
        }
        request.setAttribute(CLIENT_IP, clientIp);
        chain.doFilter(request, response);
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    private static void deny(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("{\"code\":\"IP_NOT_ALLOWED\","
                + "\"message\":\"Access from this IP address is not allowed.\"}");
    }
}
