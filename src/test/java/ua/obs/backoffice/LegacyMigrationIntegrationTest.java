package ua.obs.backoffice;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class LegacyMigrationIntegrationTest {
    @Test
    void archivesExistingCredentialsAndGrantsWithoutActivatingThemAsAuthIdentities() {
        try (var postgres = new PostgreSQLContainer("postgres:18-alpine")) {
            postgres.start();
            Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .schemas("backoffice").defaultSchema("backoffice")
                    .locations("classpath:db/migration").target(MigrationVersion.fromVersion("4"))
                    .load().migrate();
            var sql = new JdbcTemplate(new DriverManagerDataSource(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
            UUID employeeId = UUID.randomUUID();
            UUID sessionId = UUID.randomUUID();
            UUID loginAttemptId = UUID.randomUUID();
            UUID refreshTokenId = UUID.randomUUID();
            UUID refreshFamilyId = UUID.randomUUID();
            UUID auditEventId = UUID.randomUUID();
            String passwordHash = "$2a$10$preserved-legacy-credential-hash";
            byte[] encryptedMfa = {1, 2, 3, 4, 5};
            byte[] attemptDigest = new byte[32];
            byte[] refreshDigest = new byte[32];
            Arrays.fill(attemptDigest, (byte) 17);
            Arrays.fill(refreshDigest, (byte) 29);

            sql.update("""
                    INSERT INTO backoffice.staff
                        (id, username, email, full_name, role, password_hash, password_changed_at,
                         mfa_secret_encrypted, mfa_enrolled_at, created_at, updated_at)
                    VALUES (?, 'legacy.admin', 'legacy.admin@example.test', 'Legacy administrator',
                            'ADMIN', ?, now(), ?, now(), now(), now())
                    """, employeeId, passwordHash, encryptedMfa);
            sql.update("""
                    INSERT INTO backoffice.staff_permissions(staff_id, permission_code, granted_at, granted_by)
                    VALUES (?, 'ticket.manager', now(), ?)
                    """, employeeId, employeeId);
            sql.update("""
                    INSERT INTO backoffice.sessions
                        (id, staff_id, status, security_version, authenticated_at, mfa_verified_at,
                         idle_expires_at, absolute_expires_at, ip_address, user_agent)
                    VALUES (?, ?, 'ACTIVE', 0, now(), now(), now() + interval '15 minutes',
                            now() + interval '8 hours', '127.0.0.1', 'legacy-test')
                    """, sessionId, employeeId);
            sql.update("""
                    INSERT INTO backoffice.login_attempts
                        (id, staff_id, state, attempt_digest, expires_at, created_at)
                    VALUES (?, ?, 'PENDING_MFA', ?, now() + interval '5 minutes', now())
                    """, loginAttemptId, employeeId, attemptDigest);
            sql.update("""
                    INSERT INTO backoffice.refresh_tokens
                        (id, session_id, family_id, digest, expires_at, created_at)
                    VALUES (?, ?, ?, ?, now() + interval '8 hours', now())
                    """, refreshTokenId, sessionId, refreshFamilyId, refreshDigest);
            sql.update("""
                    INSERT INTO backoffice.audit_log
                        (event_id, actor, subject_staff_id, action, result, detail, occurred_at)
                    VALUES (?, ?, ?, 'STAFF_CREATED', 'SUCCESS', 'legacy audit preserved', now())
                    """, auditEventId, employeeId.toString(), employeeId);

            var result = Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .schemas("backoffice").defaultSchema("backoffice")
                    .locations("classpath:db/migration").target(MigrationVersion.fromVersion("5")).load().migrate();

            assertThat(result.migrationsExecuted).isEqualTo(1);
            assertThat(sql.queryForObject("SELECT id FROM backoffice_legacy.staff", UUID.class))
                    .isEqualTo(employeeId);
            assertThat(sql.queryForObject("SELECT password_hash FROM backoffice_legacy.staff", String.class))
                    .isEqualTo(passwordHash);
            assertThat(sql.queryForObject("SELECT mfa_secret_encrypted FROM backoffice_legacy.staff", byte[].class))
                    .containsExactly(encryptedMfa);
            assertThat(sql.queryForObject("SELECT staff_id FROM backoffice_legacy.staff_permissions", UUID.class))
                    .isEqualTo(employeeId);
            assertThat(sql.queryForObject("SELECT permission_code FROM backoffice_legacy.staff_permissions", String.class))
                    .isEqualTo("ticket.manager");
            assertThat(sql.queryForObject("SELECT granted_by FROM backoffice_legacy.staff_permissions", UUID.class))
                    .isEqualTo(employeeId);
            assertThat(sql.queryForObject("SELECT id FROM backoffice_legacy.sessions", UUID.class))
                    .isEqualTo(sessionId);
            assertThat(sql.queryForObject("SELECT staff_id FROM backoffice_legacy.sessions", UUID.class))
                    .isEqualTo(employeeId);
            assertThat(sql.queryForObject("SELECT id FROM backoffice_legacy.login_attempts", UUID.class))
                    .isEqualTo(loginAttemptId);
            assertThat(sql.queryForObject("SELECT attempt_digest FROM backoffice_legacy.login_attempts", byte[].class))
                    .containsExactly(attemptDigest);
            assertThat(sql.queryForObject("SELECT id FROM backoffice_legacy.refresh_tokens", UUID.class))
                    .isEqualTo(refreshTokenId);
            assertThat(sql.queryForObject("SELECT family_id FROM backoffice_legacy.refresh_tokens", UUID.class))
                    .isEqualTo(refreshFamilyId);
            assertThat(sql.queryForObject("SELECT digest FROM backoffice_legacy.refresh_tokens", byte[].class))
                    .containsExactly(refreshDigest);
            assertThat(sql.queryForObject("SELECT event_id FROM backoffice_legacy.audit_log", UUID.class))
                    .isEqualTo(auditEventId);
            assertThat(sql.queryForObject("SELECT subject_staff_id FROM backoffice_legacy.audit_log", UUID.class))
                    .isEqualTo(employeeId);
            assertThat(sql.queryForObject("SELECT detail FROM backoffice_legacy.audit_log", String.class))
                    .isEqualTo("legacy audit preserved");

            assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.employee_profiles", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.employee_permissions", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.audit_log", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.permissions", Integer.class)).isEqualTo(5);
            assertThat(sql.queryForList("""
                    SELECT table_name FROM information_schema.tables WHERE table_schema = 'backoffice'
                    """, String.class)).contains("permissions", "employee_profiles", "employee_permissions", "audit_log")
                    .doesNotContain("staff", "staff_permissions", "sessions", "refresh_tokens", "login_attempts");
            assertThat(sql.queryForList("""
                    SELECT table_name FROM information_schema.tables WHERE table_schema = 'backoffice_legacy'
                    """, String.class)).containsExactlyInAnyOrder(
                            "staff", "staff_permissions", "sessions", "refresh_tokens", "login_attempts", "audit_log", "permissions");
            assertThat(sql.queryForObject("""
                    SELECT count(*) FROM information_schema.referential_constraints
                    WHERE constraint_schema = 'backoffice_legacy' AND unique_constraint_schema = 'backoffice'
                    """, Integer.class)).isZero();
            assertThat(sql.update("DELETE FROM backoffice.permissions WHERE code = 'ticket.manager'")).isEqualTo(1);
            assertThat(sql.queryForObject("SELECT count(*) FROM backoffice_legacy.staff_permissions", Integer.class))
                    .isEqualTo(1);
            assertThat(sql.queryForObject("""
                    SELECT audience FROM backoffice_legacy.permissions WHERE code = 'ticket.manager'
                    """, String.class)).isEqualTo("obs-ticket-api");
            assertThat(sql.queryForObject("""
                    SELECT description FROM backoffice_legacy.permissions WHERE code = 'ticket.manager'
                    """, String.class)).isEqualTo("Робота з чергою звернень у obs-ticket-service");
        }
    }
}
