package ua.obs.backoffice.domain.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.obs.backoffice.domain.entity.Permission;

public interface PermissionRepository extends JpaRepository<Permission, String> {
    List<Permission> findAllByOrderByCodeAsc();
}
