package ua.obs.backoffice.audit;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
/** Records only mapped mutation refusals, including authentication and DTO validation before the use case. */
@Component @Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AuditHttpBoundary extends OncePerRequestFilter {
    private final AuditTrail audit;
    public AuditHttpBoundary(AuditTrail audit) { this.audit = audit; }
    private record Route(String method, Pattern path, String action, String operation, String resource, int idGroup) { }
    private record Descriptor(String action,String operation,String resource,String id) { }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) { return descriptor(request) == null; }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        Descriptor descriptor = descriptor(request);
        try { chain.doFilter(request,response); }
        catch (ServletException | RuntimeException failure) {
            boolean ambiguous = false;
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof org.springframework.transaction.TransactionSystemException || cause instanceof org.springframework.transaction.HeuristicCompletionException) { ambiguous = true; break; }
                if (cause.getCause() == cause) break;
            }
            if (!ambiguous) record(request,descriptor,"HTTP_PROCESSING_FAILED",false);
            throw failure;
        }
        if (response.getStatus() >= 400) {
            String reason = switch (response.getStatus()) { case 401 -> "AUTHENTICATION_REQUIRED"; case 403 -> "ACCESS_DENIED"; case 404 -> "NOT_FOUND"; case 409 -> "CONFLICT"; case 429 -> "RATE_LIMITED"; default -> response.getStatus() < 500 ? "INVALID_REQUEST" : "SERVICE_UNAVAILABLE"; };
            record(request,descriptor,reason,response.getStatus() < 500);
        }
    }
    private void record(HttpServletRequest request,Descriptor descriptor,String reason,boolean denied) {
        if (Boolean.TRUE.equals(request.getAttribute(AuditFailureState.RECORDED))) return;
        request.setAttribute(AuditFailureState.RECORDED,Boolean.TRUE);
        String path = request.getRequestURI();
        AuditContext context = request.getAttribute(AuditFailureState.VERIFIED_CONTEXT) instanceof AuditContext verified ? verified
                : AuditContext.anonymous(path.contains("/bank/") || path.contains("/backoffice/") ? "BACKOFFICE" : path.contains("/mobile/") ? "MOBILE" : "WEB");
        audit.failure(context,descriptor.action(),descriptor.operation(),descriptor.resource(),descriptor.id(),reason,denied);
    }
    private static Descriptor descriptor(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        for (Route route : ROUTES) if (route.method().equals(request.getMethod())) {
            var match = route.path().matcher(path);
            if (match.matches()) return new Descriptor(route.action(),route.operation(),route.resource(),route.idGroup() == 0 ? null : match.group(route.idGroup()));
        }
        return null;
    }
    private static final List<Route> ROUTES = List.of(
        new Route("POST",Pattern.compile("/api/backoffice/v1/permissions"),"PERMISSION_CREATED","CREATE","PERMISSION",0),
        new Route("PATCH",Pattern.compile("/api/backoffice/v1/permissions/([a-z][a-z0-9_.]{0,99})"),"PERMISSION_UPDATED","UPDATE","PERMISSION",1),
        new Route("DELETE",Pattern.compile("/api/backoffice/v1/permissions/([a-z][a-z0-9_.]{0,99})"),"PERMISSION_DELETED","DELETE","PERMISSION",1),
        new Route("PUT",Pattern.compile("/api/backoffice/v1/employees/([0-9a-fA-F-]{36})/permissions/[a-z][a-z0-9_.]{0,99}"),"PERMISSION_GRANTED","CREATE","EMPLOYEE_PERMISSION",0),
        new Route("DELETE",Pattern.compile("/api/backoffice/v1/employees/([0-9a-fA-F-]{36})/permissions/[a-z][a-z0-9_.]{0,99}"),"PERMISSION_REVOKED","DELETE","EMPLOYEE_PERMISSION",0));
}
