package ua.obs.backoffice.domain.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public final class EmployeePermissionId implements Serializable {
    private UUID employeeId;
    private String permissionCode;

    public EmployeePermissionId() {
    }

    public EmployeePermissionId(UUID employeeId, String permissionCode) {
        this.employeeId = employeeId;
        this.permissionCode = permissionCode;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof EmployeePermissionId that)) return false;
        return Objects.equals(employeeId, that.employeeId) && Objects.equals(permissionCode, that.permissionCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(employeeId, permissionCode);
    }
}
