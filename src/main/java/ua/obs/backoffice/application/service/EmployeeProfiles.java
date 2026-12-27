package ua.obs.backoffice.application.service;

import java.time.Clock;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.obs.backoffice.application.port.AuthDirectoryAccess;
import ua.obs.backoffice.domain.model.EmployeeIdentity;
import ua.obs.backoffice.domain.entity.EmployeeProfile;
import ua.obs.backoffice.domain.repository.EmployeeProfileRepository;

@Service
public class EmployeeProfiles {
    private final EmployeeProfileRepository profiles;
    private final AuthDirectoryAccess directory;
    private final Clock clock;

    public EmployeeProfiles(EmployeeProfileRepository profiles, AuthDirectoryAccess directory, Clock clock) {
        this.profiles = profiles;
        this.directory = directory;
        this.clock = clock;
    }

    @Transactional
    public EmployeeProfile observe(EmployeeIdentity identity) {
        profiles.observe(identity.employeeId(), identity.email(), identity.displayName(),
                String.join(",", identity.roles().stream().sorted().toList()), identity.active(), clock.instant());
        return profiles.findById(identity.employeeId()).orElseThrow();
    }

    @Transactional
    public EmployeeProfile get(UUID employeeId) {
        return observe(directory.requireEmployee(employeeId));
    }

    /** Lists locally observed profiles; current authorization always comes from Auth. */
    @Transactional(readOnly = true)
    public Page<EmployeeProfile> search(Pageable pageable) {
        return profiles.findAll(PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.ASC, "displayName").and(Sort.by("employeeId"))));
    }
}
