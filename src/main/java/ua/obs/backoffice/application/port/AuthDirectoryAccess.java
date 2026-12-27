package ua.obs.backoffice.application.port;

import java.util.UUID;
import ua.obs.backoffice.domain.model.EmployeeIdentity;

/** Looks up a known employee in Auth; implementations must fail closed on unavailable Auth. */
public interface AuthDirectoryAccess {
    EmployeeIdentity requireEmployee(UUID employeeId);
}
