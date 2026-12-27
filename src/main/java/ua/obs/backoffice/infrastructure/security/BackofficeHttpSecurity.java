package ua.obs.backoffice.infrastructure.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import java.io.IOException;
import java.util.*;

import org.springframework.context.annotation.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.*;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;
import ua.obs.backoffice.infrastructure.exception.AccessDependencyException;
import ua.obs.backoffice.infrastructure.grpc.client.GrpcAuthAccess;
import ua.obs.backoffice.infrastructure.config.NetworkProperties;
import ua.obs.backoffice.infrastructure.network.ClientIpResolver;
import ua.obs.backoffice.infrastructure.network.IpAllowlistFilter;

@Configuration
@EnableMethodSecurity
public class BackofficeHttpSecurity {
    @ConfigurationProperties("backoffice.ui")
    public record UiProperties(List<String> origins) {
        public UiProperties {
            origins = origins == null ? List.of() : List.copyOf(origins);
            for (String origin : origins) {
                var uri = java.net.URI.create(origin);
                if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                        || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) || !uri.getPath().isEmpty())
                    throw new IllegalArgumentException("CORS origins must be explicit origins");
            }
        }
    }

    @Bean
    ClientIpResolver clientIpResolver(NetworkProperties properties) {
        return new ClientIpResolver(properties);
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, NetworkProperties network, ClientIpResolver resolver,
                                 GrpcAuthAccess auth, UiProperties ui) throws Exception {
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(ui.origins());
        cors.setAllowCredentials(false);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key"));
        cors.setMaxAge(600L);
        var corsSource = new UrlBasedCorsConfigurationSource();
        corsSource.registerCorsConfiguration("/api/**", cors);
        return http.csrf(c -> c.disable()).cors(c -> c.configurationSource(corsSource))
                .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(c -> c.disable()).formLogin(c -> c.disable()).httpBasic(c -> c.disable()).logout(c -> c.disable())
                .authorizeHttpRequests(c -> c.requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers("/api/backoffice/v1/**").authenticated().anyRequest().denyAll())
                .exceptionHandling(c -> c.authenticationEntryPoint((req, res, ex) -> error(res, 401, "AUTHENTICATION_REQUIRED"))
                        .accessDeniedHandler((req, res, ex) -> error(res, 403, "ACCESS_DENIED")))
                .addFilterBefore(new IpAllowlistFilter(network, resolver), SecurityContextHolderFilter.class)
                .addFilterBefore(new BearerFilter(auth), AnonymousAuthenticationFilter.class).build();
    }

    static void error(HttpServletResponse response, int status, String code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        if (status == 401) response.setHeader("WWW-Authenticate", "Bearer");
        response.getWriter().write("{\"code\":\"" + code + "\"}");
    }

    private static final class BearerFilter extends OncePerRequestFilter {
        private final GrpcAuthAccess auth;

        BearerFilter(GrpcAuthAccess auth) {
            this.auth = auth;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
            if (!request.getRequestURI().startsWith(request.getContextPath() + "/api/backoffice/v1/")) {
                chain.doFilter(request, response);
                return;
            }
            response.setHeader("Cache-Control", "no-store");
            var headers = Collections.list(request.getHeaders("Authorization"));
            if (headers.size() != 1 || !headers.getFirst().startsWith("Bearer ")) {
                error(response, 401, "AUTHENTICATION_REQUIRED");
                return;
            }
            String token = headers.getFirst().substring(7);
            if (token.isBlank() || token.length() > 256 || token.chars().anyMatch(Character::isWhitespace)) {
                error(response, 401, "INVALID_ACCESS_TOKEN");
                return;
            }
            try {
                var principal = auth.authenticate(token, (String) request.getAttribute(IpAllowlistFilter.CLIENT_IP));
                var authorities = principal.roles().stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, token, authorities));
                SecurityContextHolder.setContext(context);
                request.setAttribute(ua.obs.backoffice.audit.AuditFailureState.VERIFIED_CONTEXT,
                        ua.obs.backoffice.audit.AuditContext.employee(principal.employeeId(),principal.sessionId()).withIpAddress(principal.clientIp()));
            } catch (AccessDependencyException failure) {
                error(response, failure.status(), failure.code());
                return;
            }
            try {
                chain.doFilter(request, response);
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }
}
