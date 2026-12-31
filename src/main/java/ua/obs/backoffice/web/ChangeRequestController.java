package ua.obs.backoffice.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ua.obs.backoffice.application.change.ChangeRequests;
import ua.obs.backoffice.web.response.ChangeRequestPageResponse;
import ua.obs.backoffice.web.response.ChangeRequestResponse;

/** Rights depend on the kind of each change, so {@link ChangeRequests} checks them. */
@RestController
@RequestMapping("/api/backoffice/v1/change-requests")
@PreAuthorize("isAuthenticated()")
public class ChangeRequestController {
    private final ChangeRequests changes;

    public ChangeRequestController(ChangeRequests changes) { this.changes = changes; }

    @GetMapping
    public ChangeRequestPageResponse list(@RequestParam(defaultValue = "true") boolean open,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page, @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return changes.list(open, page, size);
    }

    @GetMapping("/{id}")
    public ChangeRequestResponse get(@PathVariable UUID id) { return changes.get(id); }

    @PostMapping("/{id}/approve")
    public ChangeRequestResponse approve(@PathVariable UUID id) { return changes.approve(id); }

    @PostMapping("/{id}/reject")
    public ChangeRequestResponse reject(@PathVariable UUID id) { return changes.reject(id); }
}
