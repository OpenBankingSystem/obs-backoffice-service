package ua.obs.backoffice.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "employee_permissions", schema = "backoffice")
@IdClass(EmployeePermissionId.class)
public class EmployeePermission {
    @Id
    @Column(name = "employee_id")
    private UUID employeeId;

    @Id
    @Column(name = "permission_code")
    private String permissionCode;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;

    @Column(name = "granted_by", nullable = false)
    private UUID grantedBy;

    protected EmployeePermission() {
    }

    public EmployeePermission(UUID employeeId, String permissionCode, UUID grantedBy, Instant grantedAt) {
        this.employeeId = employeeId;
        this.permissionCode = permissionCode;
        this.grantedBy = grantedBy;
        this.grantedAt = grantedAt;
    }

    public UUID employeeId() { return employeeId; }
    public String permissionCode() { return permissionCode; }
    public UUID grantedBy() { return grantedBy; }
    public Instant grantedAt() { return grantedAt; }
}
