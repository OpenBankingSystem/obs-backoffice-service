package ua.obs.backoffice.domain.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.obs.backoffice.domain.entity.EmployeePermission;
import ua.obs.backoffice.domain.entity.EmployeePermissionId;

public interface EmployeePermissionRepository extends JpaRepository<EmployeePermission, EmployeePermissionId> {
    List<EmployeePermission> findByEmployeeIdOrderByPermissionCodeAsc(UUID employeeId);
    void deleteByEmployeeIdAndPermissionCode(UUID employeeId, String permissionCode);
    boolean existsByEmployeeIdAndPermissionCode(UUID employeeId, String permissionCode);
    long countByPermissionCode(String permissionCode);
}
