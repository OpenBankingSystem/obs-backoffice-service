package ua.obs.backoffice.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.domain.entity.AuditLogEntry;
import ua.obs.backoffice.domain.repository.AuditLogRepository;

@Service
public class AuditTrail {
    public static final String SYSTEM_ACTOR = "obs-backoffice-service";

    private final AuditLogRepository repository;
    private final Clock clock;

    public AuditTrail(AuditLogRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public void record(String actor, UUID subjectEmployeeId, String action, String result, String detail) {
        repository.save(new AuditLogEntry(actor, subjectEmployeeId, action, result, detail, clock.instant()));
    }

    @Transactional(readOnly = true)
    public Page<AuditLogEntry> search(UUID employeeId, String action, Instant from, Instant to, Pageable pageable) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BackofficeProblem(400, "INVALID_DATE_RANGE");
        }
        List<Specification<AuditLogEntry>> filters = new ArrayList<>();
        if (employeeId != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("subjectEmployeeId"), employeeId));
        }
        if (action != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("action"), action));
        }
        if (from != null) {
            filters.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
        }
        if (to != null) {
            filters.add((root, query, cb) -> cb.lessThanOrEqualTo(root.get("occurredAt"), to));
        }
        Specification<AuditLogEntry> spec = filters.stream().reduce(Specification::and)
                .orElse((root, query, cb) -> cb.conjunction());
        var sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "occurredAt"));
        return repository.findAll(spec, sorted);
    }
}
