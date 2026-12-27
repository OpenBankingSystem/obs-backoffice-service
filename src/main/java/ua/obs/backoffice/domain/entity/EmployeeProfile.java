package ua.obs.backoffice.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** A last-observed projection for business display. It cannot authenticate or authorize an employee. */
@Entity
@Table(name = "employee_profiles", schema = "backoffice")
public class EmployeeProfile {
    @Id
    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(name = "display_name", nullable = false, length = 255)
    private String displayName;

    @Column(name = "role_names", nullable = false, length = 100)
    private String roleNames;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    protected EmployeeProfile() {
    }

    public UUID employeeId() { return employeeId; }
    public String email() { return email; }
    public String displayName() { return displayName; }
    public Set<String> roles() {
        return Arrays.stream(roleNames.split(",")).filter(role -> !role.isBlank()).collect(Collectors.toUnmodifiableSet());
    }
    public boolean active() { return active; }
    public Instant observedAt() { return observedAt; }
}
