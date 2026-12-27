package ua.obs.backoffice.domain.repository;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import ua.obs.backoffice.domain.entity.EmployeeProfile;

public interface EmployeeProfileRepository extends JpaRepository<EmployeeProfile, UUID> {
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO backoffice.employee_profiles
                (employee_id, email, display_name, role_names, active, observed_at)
            VALUES (:employeeId, :email, :displayName, :roleNames, :active, :observedAt)
            ON CONFLICT (employee_id) DO UPDATE SET
                email = EXCLUDED.email, display_name = EXCLUDED.display_name,
                role_names = EXCLUDED.role_names, active = EXCLUDED.active,
                observed_at = EXCLUDED.observed_at
            WHERE backoffice.employee_profiles.observed_at <= EXCLUDED.observed_at
            """, nativeQuery = true)
    void observe(@Param("employeeId") UUID employeeId, @Param("email") String email,
            @Param("displayName") String displayName, @Param("roleNames") String roleNames,
            @Param("active") boolean active, @Param("observedAt") Instant observedAt);
}
