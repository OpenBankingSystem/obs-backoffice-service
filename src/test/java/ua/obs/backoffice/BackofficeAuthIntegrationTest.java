package ua.obs.backoffice;

import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.nio.ByteBuffer;
import java.time.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.*;
import ua.obs.backoffice.infrastructure.config.AuthDependencyProperties;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.exception.AccessDependencyException;
import ua.obs.backoffice.infrastructure.grpc.client.GrpcAuthAccess;
import ua.obs.backoffice.support.TestGrpcChannels;
import ua.obs.backoffice.support.TestTlsMaterial;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest
@AutoConfigureMockMvc
class BackofficeAuthIntegrationTest {
    static final PostgreSQLContainer AUTH_DB = new PostgreSQLContainer("postgres:18-alpine");
    static final PostgreSQLContainer BUSINESS_DB = new PostgreSQLContainer("postgres:18-alpine");
    static final TestTlsMaterial TLS;
    static final Process AUTH_PROCESS;
    static final JdbcTemplate AUTH_SQL;
    static final int AUTH_HTTP;
    static final int AUTH_GRPC;
    static final String PASSWORD = "a sufficiently long test password";
    static final ObjectMapper JSON = new ObjectMapper();
    static {
        try {
            TLS = new TestTlsMaterial(); AUTH_DB.start(); BUSINESS_DB.start();
            AUTH_HTTP = freePort(); AUTH_GRPC = freePort();
            AUTH_SQL = new JdbcTemplate(new DriverManagerDataSource(AUTH_DB.getJdbcUrl(), AUTH_DB.getUsername(), AUTH_DB.getPassword()));
            Path jar = Path.of(System.getProperty("backoffice.auth.jar", "../obs-backoffice-auth/target/obs-backoffice-auth-0.1.0-SNAPSHOT.jar")).toAbsolutePath().normalize();
            if (!Files.isRegularFile(jar)) throw new IllegalStateException("Build sibling Auth first: use scripts/verify.sh");
            List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin/java").toString(), "-jar", jar.toString()));
            Map<String,String> properties = new LinkedHashMap<>();
            properties.put("server.port", Integer.toString(AUTH_HTTP));
            properties.put("spring.grpc.server.port", Integer.toString(AUTH_GRPC));
            properties.put("spring.datasource.url", AUTH_DB.getJdbcUrl());
            properties.put("spring.datasource.username", AUTH_DB.getUsername()); properties.put("spring.datasource.password", AUTH_DB.getPassword());
            properties.put("spring.ssl.bundle.pem.auth-server.keystore.certificate", TLS.serverCertificate().toString());
            properties.put("spring.ssl.bundle.pem.auth-server.keystore.private-key", TLS.serverPrivateKey().toString());
            properties.put("spring.ssl.bundle.pem.auth-server.truststore.certificate", TLS.ca().toString());
            properties.put("backoffice.transport.readers", "spiffe://obs.local/backoffice-service");
            properties.put("backoffice.mfa.encryption-key", Base64.getEncoder().encodeToString(new byte[32]));
            properties.put("backoffice.network.allowed-cidrs", "127.0.0.1/32,10.0.0.0/24");
            properties.put("obs.audit.relay-enabled","false");
            properties.put("backoffice.bootstrap.enabled", "false"); properties.put("backoffice.login.entra.enabled", "false");
            properties.put("backoffice.login.ad.enabled", "false"); properties.put("server.servlet.session.cookie.secure", "false");
            properties.forEach((key,value) -> command.add("--" + key + "=" + value));
            AUTH_PROCESS = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(TLS.directory().resolve("auth.log").toFile()).start();
            Runtime.getRuntime().addShutdownHook(new Thread(AUTH_PROCESS::destroyForcibly));
            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
            long deadline = System.nanoTime() + Duration.ofSeconds(45).toNanos(); boolean ready = false;
            while (System.nanoTime() < deadline && AUTH_PROCESS.isAlive()) {
                try {
                    if (client.send(HttpRequest.newBuilder(URI.create("http://localhost:"+AUTH_HTTP+"/actuator/health")).timeout(Duration.ofSeconds(1)).GET().build(), HttpResponse.BodyHandlers.discarding()).statusCode()==200) { ready=true; break; }
                } catch (Exception ignored) {}
                Thread.sleep(100);
            }
            if (!ready) throw new IllegalStateException("Auth test process did not start: " + Files.readString(TLS.directory().resolve("auth.log")));
        } catch (Exception failure) { throw new ExceptionInInitializerError(failure); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", BUSINESS_DB::getJdbcUrl); p.add("spring.datasource.username", BUSINESS_DB::getUsername); p.add("spring.datasource.password", BUSINESS_DB::getPassword);
        p.add("backoffice.auth.endpoint", () -> "localhost:" + AUTH_GRPC);
        p.add("backoffice.activity-scopes", () -> "");
        p.add("backoffice.services.endpoints.report", () -> "");
        p.add("backoffice.auth.certificate", () -> TLS.clientCertificate().toString()); p.add("backoffice.auth.private-key", () -> TLS.clientPrivateKey().toString()); p.add("backoffice.auth.ca", () -> TLS.ca().toString());
        p.add("backoffice.network.allowed-cidrs", () -> "127.0.0.1/32,10.0.0.0/24");
        p.add("backoffice.ui.origins", () -> "https://backoffice.example.test");
        p.add("management.otlp.metrics.export.enabled", () -> false); p.add("management.tracing.export.otlp.enabled", () -> false);
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate sql;

    @BeforeEach void reset() {
        AUTH_SQL.execute("TRUNCATE access_grants, spring_session, login_challenge, login_rate, employee_roles, employees, audit_events CASCADE");
        sql.execute("TRUNCATE backoffice.employee_profiles, backoffice.employee_permissions, backoffice.audit_log, backoffice.audit_outbox CASCADE");
        sql.update("DELETE FROM backoffice.permissions WHERE code = 'custom.read'");
    }
    @AfterAll static void close() throws Exception { AUTH_PROCESS.destroy(); AUTH_PROCESS.waitFor(5, java.util.concurrent.TimeUnit.SECONDS); AUTH_PROCESS.destroyForcibly(); AUTH_DB.stop(); BUSINESS_DB.stop(); TLS.close(); }

    @Test void browserCanPreflightIdempotentMutationsOnlyFromConfiguredOrigin() throws Exception {
        var allowed = mvc.perform(options("/api/backoffice/v1/companies")
                .header("Origin", "https://backoffice.example.test")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type,idempotency-key")).andReturn().getResponse();
        assertThat(allowed.getStatus()).isEqualTo(200);
        assertThat(allowed.getHeader("Access-Control-Allow-Headers")).containsIgnoringCase("idempotency-key");
        var denied = mvc.perform(options("/api/backoffice/v1/companies")
                .header("Origin", "https://other.example.test")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,idempotency-key")).andReturn().getResponse();
        assertThat(denied.getStatus()).isEqualTo(403);
    }

    @Test void noAnonymousCookieOrPendingMfaAccess() throws Exception {
        assertThat(call(get("/api/backoffice/v1/me"), null)).isEqualTo(401);
        assertThat(mvc.perform(get("/api/backoffice/v1/me").cookie(new jakarta.servlet.http.Cookie("BOSESSION","pretend"))).andReturn().getResponse().getStatus()).isEqualTo(401);
        var user = seed("MANAGER"); var client = new AuthClient();
        assertThat(client.post("/api/auth/login", credentials(user)).statusCode()).isEqualTo(200);
        assertThat(client.post("/api/auth/token", "{\"audience\":\"obs-backoffice-api\"}").statusCode()).isEqualTo(401);
        assertThat(call(get("/api/backoffice/v1/me"), "pretend")).isEqualTo(401);
    }

    @Test void allFiveRolesUseOneAuthIdentityAndReadOnlyRolesCannotWrite() throws Exception {
        for (String role : List.of("MANAGER", "ADMIN", "SUPER_ADMIN", "REGULATOR", "SECURITY")) {
            var user = login(role);
            var result = request(get("/api/backoffice/v1/me"), user.token());
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            assertThat(JSON.readTree(result.getResponse().getContentAsString()).get("employee").get("employeeId").asText()).isEqualTo(user.id().toString());
            int auditStatus = call(get("/api/backoffice/v1/audit-log"), user.token());
            assertThat(auditStatus).isEqualTo(Set.of("SUPER_ADMIN","SECURITY","REGULATOR").contains(role)?200:403);
            int catalogWrite = call(post("/api/backoffice/v1/permissions").contentType("application/json").content("{\"code\":\"custom.read\",\"audience\":\"custom-api\",\"description\":\"Read\"}"), user.token());
            assertThat(catalogWrite).isEqualTo(role.equals("SUPER_ADMIN")?201:403);
            if (catalogWrite==201) sql.update("DELETE FROM backoffice.permissions WHERE code='custom.read'");
        }
        assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.audit_outbox WHERE payload::jsonb->>'action'='PERMISSION_CREATED' AND payload::jsonb->>'outcome'='AUDIT_OUTCOME_SUCCESS'",Long.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.audit_outbox WHERE payload::jsonb->>'action'='PERMISSION_CREATED' AND payload::jsonb->>'outcome'='AUDIT_OUTCOME_DENIED'",Long.class)).isEqualTo(4);
        assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.employee_profiles", Integer.class)).isEqualTo(5);
        assertThat(sql.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema='backoffice'",String.class)).doesNotContain("staff","sessions","refresh_tokens","login_attempts");
    }

    @Test void adminCannotGrantPrivilegedPermissionsOrChangePrivilegedEmployee() throws Exception {
        var manager = login("MANAGER"); var admin = login("ADMIN"); var superAdmin = login("SUPER_ADMIN");
        String route = "/api/backoffice/v1/employees/" + manager.id() + "/permissions/";
        assertThat(call(put(route + "ticket.manager"), admin.token())).isEqualTo(204);
        assertThat(call(put(route + "backoffice.admin"), admin.token())).isEqualTo(403);
        assertThat(call(put("/api/backoffice/v1/employees/"+superAdmin.id()+"/permissions/ticket.manager"),admin.token())).isEqualTo(403);
        assertThat(call(put(route + "ticket.admin"), superAdmin.token())).isEqualTo(204);
        assertThat(call(put(route + "ticket.manager"), manager.token())).isEqualTo(403);
        assertThat(call(get("/api/backoffice/v1/employees/"+admin.id()), manager.token())).isEqualTo(403);
        assertThat(sql.queryForObject("SELECT actor FROM backoffice.audit_log WHERE action='PERMISSION_GRANTED' AND detail='ticket.manager'",String.class)).isEqualTo(admin.id().toString());
        assertThat(call(get("/api/backoffice/v1/employees/"+manager.id()+"/permissions"), manager.token())).isEqualTo(200);
    }

    @Test void logoutDisableRoleChangeAndExpiryInvalidateExistingTokensImmediately() throws Exception {
        var user = login("MANAGER");
        assertThat(call(get("/api/backoffice/v1/me"),user.token())).isEqualTo(200);
        assertThat(user.client().post("/api/auth/logout","{}").statusCode()).isEqualTo(200);
        assertThat(call(get("/api/backoffice/v1/me"),user.token())).isEqualTo(401);
        user = login("MANAGER");
        AUTH_SQL.update("UPDATE employees SET active=false,credential_version=credential_version+1 WHERE id=?",user.id());
        assertThat(call(get("/api/backoffice/v1/me"),user.token())).isEqualTo(401);
        user = login("MANAGER");
        AUTH_SQL.update("UPDATE employees SET credential_version=credential_version+1 WHERE id=?",user.id());
        assertThat(call(get("/api/backoffice/v1/me"),user.token())).isEqualTo(401);
        user = login("MANAGER");
        AUTH_SQL.update("UPDATE access_grants SET expires_at=now()-interval '1 second' WHERE employee_id=?",user.id());
        assertThat(call(get("/api/backoffice/v1/me"),user.token())).isEqualTo(401);
        user = login("MANAGER");
        AUTH_SQL.update("UPDATE spring_session SET expiry_time=0,last_access_time=0");
        assertThat(call(get("/api/backoffice/v1/me"),user.token())).isEqualTo(401);
    }

    @Test void ipAudienceAndLegacyRoutesCannotBypassAuth() throws Exception {
        var user = login("SUPER_ADMIN");
        assertThat(call(get("/api/backoffice/v1/me").with(r->{r.setRemoteAddr("192.0.2.5");return r;}).header("X-Forwarded-For","127.0.0.1"),user.token())).isEqualTo(403);
        assertThat(call(get("/api/backoffice/v1/me").with(r->{r.setRemoteAddr("10.0.0.2");return r;}),user.token())).isEqualTo(401);
        assertThat(user.client().post("/api/auth/token","{\"audience\":\"other-api\"}").statusCode()).isEqualTo(400);
        assertThat(call(post("/api/backoffice/v1/staff").contentType("application/json").content("{}"),user.token())).isEqualTo(404);
        assertThat(call(post("/api/backoffice/v1/staff/"+user.id()+"/reset-password"),user.token())).isEqualTo(404);
        assertThat(call(get("/api/backoffice/v1/employees/not-a-uuid"),user.token())).isEqualTo(400);
        assertThat(call(get("/api/backoffice/v1/employees").param("size","1000"),user.token())).isEqualTo(400);
    }

    @Test void deniedWorkloadAndUnavailableAuthFailClosed() throws Exception {
        var user = login("MANAGER");
        var denied = TLS.deniedChannel("localhost:"+AUTH_GRPC);
        try {
            assertThatThrownBy(()->ua.obs.backoffice.auth.api.v1.AuthAccessServiceGrpc.newBlockingStub(denied).withDeadlineAfter(3,java.util.concurrent.TimeUnit.SECONDS)
                    .resolveAccessContext(ua.obs.backoffice.auth.api.v1.ResolveAccessContextRequest.newBuilder().setAccessToken(user.token()).setExpectedAudience("obs-backoffice-api").setClientIp("127.0.0.1").build()))
                    .isInstanceOfSatisfying(io.grpc.StatusRuntimeException.class,e->assertThat(e.getStatus().getCode()).isEqualTo(io.grpc.Status.Code.PERMISSION_DENIED));
        } finally { denied.shutdownNow(); }
        var noServices = new BusinessServicesProperties(null,null,null,null,Map.of());
        var absentAuth = new AuthDependencyProperties(null,null,null,null,null,null);
        try (var channels = new TestGrpcChannels(absentAuth,noServices)) {
            var absent = new GrpcAuthAccess(absentAuth,channels.factory(),Clock.systemUTC());
            assertThatThrownBy(()->absent.authenticate(user.token(),"127.0.0.1")).isInstanceOfSatisfying(AccessDependencyException.class,e->assertThat(e.status()).isEqualTo(503));
        }
        var unavailableAuth = new AuthDependencyProperties("localhost:"+freePort(),
                TLS.clientCertificate().toString(),TLS.clientPrivateKey().toString(),TLS.ca().toString(),null,Duration.ofMillis(250));
        try (var channels = new TestGrpcChannels(unavailableAuth,noServices)) {
            var unavailable = new GrpcAuthAccess(unavailableAuth,channels.factory(),Clock.systemUTC());
            assertThatThrownBy(()->unavailable.authenticate(user.token(),"127.0.0.1"))
                    .isInstanceOfSatisfying(AccessDependencyException.class,e->assertThat(e.status()).isEqualTo(503));
        }
    }

    @Test void allBusinessRoutesRequireMfaAndReadOnlyRolesCannotMutate() throws Exception {
        String company = "019c0000-0000-7000-8000-000000000001";
        String customer = "019c0000-0000-7000-8000-000000000002";
        var reads = List.of("/companies", "/customer-users", "/companies/" + company + "/memberships",
                "/companies/" + company + "/accounts", "/companies/" + company + "/account-policy",
                "/companies/" + company + "/users/" + customer + "/account-policy", "/payments");
        for (var path : reads) assertThat(call(get("/api/backoffice/v1" + path), null)).isEqualTo(401);
        var manager = login("MANAGER");
        for (var path : reads) assertThat(call(get("/api/backoffice/v1" + path), manager.token())).isEqualTo(403);
        for (var role : List.of("ADMIN", "SUPER_ADMIN", "SECURITY", "REGULATOR")) {
            var reader = login(role);
            // Disabled business dependencies fail closed after the verified role check.
            for (var path : reads) assertThat(call(get("/api/backoffice/v1" + path), reader.token())).isEqualTo(503);
            if (Set.of("SECURITY", "REGULATOR").contains(role)) {
                assertThat(call(post("/api/backoffice/v1/companies").header("Idempotency-Key", "role-check")
                        .contentType("application/json").content("{}"), reader.token())).isEqualTo(403);
                assertThat(call(put("/api/backoffice/v1/companies/" + company + "/account-policy")
                        .header("Idempotency-Key", "role-check").contentType("application/json")
                        .content("{\"expectedRevision\":0,\"definition\":{}}"), reader.token())).isEqualTo(403);
            }
        }
        assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.audit_log WHERE result='UNKNOWN'", Integer.class)).isPositive();
    }

    @Test void activityReportPermissionMigratesButNeverGrantsAnUnassignedManagerAccess() throws Exception {
        var manager = login("MANAGER");
        var admin = login("ADMIN");
        var reader = login("SECURITY");
        String permission = "/api/backoffice/v1/employees/" + manager.id() + "/permissions/reports.activity.read";
        assertThat(call(put(permission), admin.token())).isEqualTo(204);
        String filter = """
                {"clientId":"019c0000-0000-7000-8000-000000000001","from":"2026-01-01","to":"2026-01-31"}
                """;
        for (String suffix : List.of("", ".csv")) {
            String path = "/api/backoffice/v1/reports/activity" + suffix;
            assertThat(call(post(path).contentType("application/json").content(filter), null)).isEqualTo(401);
            assertThat(call(post(path).contentType("application/json").content(filter), manager.token())).isEqualTo(403);
            assertThat(call(post(path).contentType("application/json").content(filter), admin.token())).isEqualTo(403);
            // The unconfigured report peer is reached only for an authorised reader.
            assertThat(call(post(path).contentType("application/json").content(filter), reader.token())).isEqualTo(503);
        }
        assertThat(call(delete(permission), admin.token())).isEqualTo(204);
    }

    @Test void managerOperationalGrantsAreLiveAndCannotAuthorizeCustomerAdministration() throws Exception {
        var manager = login("MANAGER"); var admin = login("ADMIN");
        String grants = "/api/backoffice/v1/employees/" + manager.id() + "/permissions/";
        for (var permission : List.of("corporate.clients.read", "corporate.clients.manage", "account.limits.manage", "payments.read", "customers.users.manage"))
            assertThat(call(put(grants + permission), admin.token())).isEqualTo(204);
        assertThat(call(get("/api/backoffice/v1/payments"), manager.token())).isEqualTo(503);
        assertThat(call(post("/api/backoffice/v1/companies").header("Idempotency-Key", "manager-create")
                .contentType("application/json").content("{}"), manager.token())).isEqualTo(503);
        assertThat(call(post("/api/backoffice/v1/customer-users/identities").header("Idempotency-Key", "manager-create")
                .contentType("application/json").content("{}"), manager.token())).isEqualTo(403);
        assertThat(call(post("/api/backoffice/v1/companies").contentType("application/json").content("{}"), manager.token())).isEqualTo(400);
        assertThat(call(delete(grants + "payments.read"), admin.token())).isEqualTo(204);
        assertThat(call(get("/api/backoffice/v1/payments"), manager.token())).isEqualTo(403);
        assertThat(sql.queryForObject("SELECT count(*) FROM backoffice.audit_log WHERE actor=? AND action='COMPANY_CREATE' AND result='ATTEMPT'",
                Integer.class, manager.id().toString())).isEqualTo(1);
    }

    record Seed(UUID id,String email) {}
    record User(UUID id,String token,AuthClient client) {}
    private Seed seed(String role) {
        UUID id=UUID.randomUUID(); String email=id+"@obs.test";
        String hash=new Argon2PasswordEncoder(16,32,1,65536,3).encode(PASSWORD);
        AUTH_SQL.update("INSERT INTO employees(id,email,display_name,password_hash,auth_method,active,credential_version,last_totp_counter,failed_login_attempts,created_at,updated_at,row_version) VALUES (?,?,?,?,'LOCAL',true,1,-1,0,now(),now(),0)",id,email,"Employee "+role,hash);
        AUTH_SQL.update("INSERT INTO employee_roles(employee_id,role) VALUES (?,?)",id,role);
        return new Seed(id,email);
    }
    private User login(String role) throws Exception {
        var seed=seed(role); var client=new AuthClient();
        assertThat(client.post("/api/auth/login",credentials(seed)).statusCode()).isEqualTo(200);
        var setup=client.post("/api/auth/mfa/setup","{}"); assertThat(setup.statusCode()).isEqualTo(200);
        String secret=JSON.readTree(setup.body()).get("secret").asText();
        assertThat(client.post("/api/auth/mfa/verify","{\"code\":\""+code(secret)+"\"}").statusCode()).isEqualTo(200);
        var token=client.post("/api/auth/token","{\"audience\":\"obs-backoffice-api\"}"); assertThat(token.statusCode()).isEqualTo(200);
        return new User(seed.id(),JSON.readTree(token.body()).get("accessToken").asText(),client);
    }
    private static String credentials(Seed user) throws Exception { return JSON.writeValueAsString(Map.of("email",user.email(),"password",PASSWORD,"method","LOCAL")); }
    private int call(MockHttpServletRequestBuilder request,String token) throws Exception { return request(request,token).getResponse().getStatus(); }
    private MvcResult request(MockHttpServletRequestBuilder request,String token) throws Exception { if(token!=null)request.header("Authorization","Bearer "+token); return mvc.perform(request).andReturn(); }
    static final class AuthClient {
        final HttpClient client=HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).connectTimeout(Duration.ofSeconds(3)).build();
        HttpResponse<String> get(String path) throws Exception { return client.send(HttpRequest.newBuilder(URI.create("http://localhost:"+AUTH_HTTP+path)).timeout(Duration.ofSeconds(5)).GET().build(),HttpResponse.BodyHandlers.ofString()); }
        HttpResponse<String> post(String path,String body) throws Exception {
            var csrf=JSON.readTree(get("/api/auth/csrf").body());
            return client.send(HttpRequest.newBuilder(URI.create("http://localhost:"+AUTH_HTTP+path)).timeout(Duration.ofSeconds(5))
                    .header("Content-Type","application/json").header(csrf.get("headerName").asText(),csrf.get("token").asText()).POST(HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
        }
    }
    static int freePort() throws Exception { try(var socket=new java.net.ServerSocket(0)){return socket.getLocalPort();} }
    private static String code(String secret) throws Exception {
        var bytes=new java.io.ByteArrayOutputStream();int buffer=0,bits=0;
        for(char c:secret.toCharArray()){buffer=(buffer<<5)|"ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c);bits+=5;if(bits>=8){bits-=8;bytes.write((buffer>>bits)&255);}}
        Mac mac=Mac.getInstance("HmacSHA1");mac.init(new SecretKeySpec(bytes.toByteArray(),"HmacSHA1"));byte[] hash=mac.doFinal(ByteBuffer.allocate(8).putLong(Instant.now().getEpochSecond()/30).array());int offset=hash[19]&15;
        int value=((hash[offset]&127)<<24)|((hash[offset+1]&255)<<16)|((hash[offset+2]&255)<<8)|(hash[offset+3]&255);return String.format(Locale.ROOT,"%06d",value%1_000_000);
    }
}
