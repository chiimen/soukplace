package tn.soukplace;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.security.Principal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SoukPlacePostgresIT {
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:17");
    private static final String MFA_TEST_EMAIL = "admin-it@example.test";
    private static final Pattern CSRF_FIELD =
        Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("SOUKPLACE_PUBLIC_BASE_URL", () -> "http://127.0.0.1");
        registry.add("SOUKPLACE_MFA_KEY",
            () -> Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("SOUKPLACE_MFA_BOOTSTRAP_EMAIL", () -> MFA_TEST_EMAIL);
        registry.add("SOUKPLACE_MFA_BOOTSTRAP_SECRET", () -> "A".repeat(32));
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate database;

    @Autowired
    private AdminMfaController adminMfa;

    @Autowired
    private PasswordEncoder passwords;

    @Test
    void publicApiReturnsTheTwelveStandsSeededByFlyway() {
        var response = http.getForEntity("/api/stands", StandView[].class);

        assertEquals(200, response.getStatusCode().value());
        StandView[] stands = response.getBody();
        assertNotNull(stands);
        assertEquals(12, stands.length);
    }

    @Test
    @Transactional
    void persistsAnUnassignedApplicationForItsOwner() {
        UUID applicant = createApplicant();
        UUID application = createApplication(applicant);

        var row = database.queryForMap("""
            SELECT applicant_id, minimum_area, electricity_required, assigned_stand_code
            FROM stand_application WHERE id = ?
            """, application);

        assertEquals(applicant, row.get("applicant_id"));
        assertEquals(4, row.get("minimum_area"));
        assertEquals(true, row.get("electricity_required"));
        assertNull(row.get("assigned_stand_code"));
    }

    @Test
    @Transactional
    void rejectsASecondAssignmentOfTheSameStand() {
        UUID applicant = createApplicant();
        UUID first = createApplication(applicant);
        UUID second = createApplication(applicant);

        String assign = """
            UPDATE stand_application SET assigned_stand_code = 'B1' WHERE id = ?
            """;

        assertEquals(1, database.update(assign, first));
        assertThrows(DuplicateKeyException.class, () -> database.update(assign, second));
    }

    @Test
    @Transactional
    void rejectsInvalidTotpThenAcceptsValidCode() throws Exception {
        UUID adminId = UUID.randomUUID();
        database.update("""
            INSERT INTO user_account (id, email, password_hash, email_verified_at, role)
            VALUES (?, ?, 'fixture-unused', now(), 'ADMIN')
            """, adminId, MFA_TEST_EMAIL);

        var authentication =
            new UsernamePasswordAuthenticationToken(MFA_TEST_EMAIL, null);
        var csrf = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "fixture-token");
        var request = new MockHttpServletRequest();
        request.getSession(true);

        try {
            var rejected = adminMfa.verify(
                "invalid", csrf, authentication, request, new MockHttpServletResponse());

            assertEquals(400, rejected.getStatusCode().value());
            assertEquals(Integer.valueOf(1), database.queryForObject("""
                SELECT failed_attempts FROM admin_totp WHERE user_id = ?
                """, Integer.class, adminId));

            var accepted = adminMfa.verify(
                currentFixtureTotp(), csrf, authentication, request,
                new MockHttpServletResponse());

            assertEquals(303, accepted.getStatusCode().value());
            assertEquals("/admin", accepted.getHeaders().getFirst("Location"));
            assertEquals(Boolean.TRUE, database.queryForObject("""
                SELECT verified_at IS NOT NULL AND failed_attempts = 0
                FROM admin_totp WHERE user_id = ?
                """, Boolean.class, adminId));

            var elevated = SecurityContextHolder.getContext().getAuthentication();
            assertNotNull(elevated);
            assertTrue(elevated.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority())));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void exhibitorNeedsTotpAndCannotReuseAnAcceptedCode() throws Exception {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        String password = "Fixture-SoukPlace-17";

        database.update("""
            INSERT INTO user_account (id, email, password_hash, totp_enrolled_at, role)
            VALUES (?, ?, ?, now(), 'EXPOSANT')
            """, id, email, passwords.encode(password));

        try {
            database.update("""
                INSERT INTO exhibitor_totp
                    (user_id, encrypted_secret, verified_at, last_used_step)
                VALUES (?, ?, now(), 0)
                """, id, adminMfa.encrypt(new byte[20]));

            HttpClient firstSession = newBrowserSession();
            String csrf = loginExhibitor(firstSession, email, password);
            assertEquals(403, get(firstSession, "/exposant").statusCode());

            String code = currentFixtureTotp();
            var accepted = post(firstSession, "/exposant/mfa",
                "_csrf=" + encode(csrf) + "&code=" + encode(code));

            assertEquals(303, accepted.statusCode());
            assertEquals("/exposant", redirectPath(accepted));
            assertEquals(200, get(firstSession, "/exposant").statusCode());

            HttpClient secondSession = newBrowserSession();
            String nextCsrf = loginExhibitor(secondSession, email, password);
            assertEquals(403, get(secondSession, "/exposant").statusCode());

            var replay = post(secondSession, "/exposant/mfa",
                "_csrf=" + encode(nextCsrf) + "&code=" + encode(code));

            assertEquals(400, replay.statusCode());
            assertEquals(403, get(secondSession, "/exposant").statusCode());
        } finally {
            database.update("DELETE FROM user_account WHERE id = ?", id);
        }
    }

    @Test
    void firstExhibitorLoginEnrollsAuthenticatorAfterValidCode() throws Exception {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        String password = "Fixture-SoukPlace-17";

        database.update("""
            INSERT INTO user_account (id, email, password_hash, totp_enrolled_at, role)
            VALUES (?, ?, ?, now(), 'EXPOSANT')
            """, id, email, passwords.encode(password));

        try {
            HttpClient browser = newBrowserSession();
            String csrf = loginExhibitor(browser, email, password);
            assertEquals(403, get(browser, "/exposant").statusCode());

            var rejected = post(browser, "/exposant/mfa",
                "_csrf=" + encode(csrf) + "&code=invalid");
            assertEquals(400, rejected.statusCode());
            assertTrue(rejected.body().contains("data:image/png;base64,"));
            assertEquals(Integer.valueOf(0), database.queryForObject("""
                SELECT count(*) FROM exhibitor_totp WHERE user_id = ?
                """, Integer.class, id));
            assertEquals(403, get(browser, "/exposant").statusCode());

            String code = enrollmentCode(rejected.body());
            var accepted = post(browser, "/exposant/mfa",
                "_csrf=" + encode(csrfToken(rejected.body())) + "&code=" + encode(code));
            assertEquals(303, accepted.statusCode());
            assertEquals("/exposant", redirectPath(accepted));
            assertEquals(200, get(browser, "/exposant").statusCode());
            assertEquals(Boolean.TRUE, database.queryForObject("""
                SELECT verified_at IS NOT NULL
                   AND octet_length(encrypted_secret) > 20
                   AND last_used_step > 0
                FROM exhibitor_totp WHERE user_id = ?
                """, Boolean.class, id));

            HttpClient nextSession = newBrowserSession();
            loginExhibitor(nextSession, email, password);
            var nextChallenge = get(nextSession, "/exposant/mfa");
            assertEquals(200, nextChallenge.statusCode());
            assertTrue(!nextChallenge.body().contains("data:image/png;base64,"));
        } finally {
            database.update("DELETE FROM user_account WHERE id = ?", id);
        }
    }

    private String loginExhibitor(HttpClient browser, String email, String password)
            throws Exception {
        var login = get(browser, "/login");
        assertEquals(200, login.statusCode());

        var authenticated = post(browser, "/login",
            "_csrf=" + encode(csrfToken(login.body()))
                + "&username=" + encode(email)
                + "&password=" + encode(password));

        assertEquals(302, authenticated.statusCode());
        assertEquals("/exposant/mfa", redirectPath(authenticated));

        var challenge = get(browser, "/exposant/mfa");
        assertEquals(200, challenge.statusCode());
        return csrfToken(challenge.body());
    }

    private static HttpClient newBrowserSession() {
        return HttpClient.newBuilder()
            .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER))
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    }

    private HttpResponse<String> get(HttpClient browser, String path) throws Exception {
        var request = HttpRequest.newBuilder(localUri(path))
            .timeout(Duration.ofSeconds(30))
            .GET()
            .build();
        return browser.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(HttpClient browser, String path, String form)
            throws Exception {
        var request = HttpRequest.newBuilder(localUri(path))
            .timeout(Duration.ofSeconds(30))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build();
        return browser.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI localUri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static String redirectPath(HttpResponse<?> response) {
        return URI.create(response.headers().firstValue("Location").orElseThrow()).getPath();
    }

    private static String csrfToken(String page) {
        var match = CSRF_FIELD.matcher(page);
        assertTrue(match.find(), "Le formulaire doit contenir un jeton CSRF.");
        return match.group(1);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    @Test
    void createsExhibitorOnlyAfterValidEnrollmentCode() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        HttpClient browser = newBrowserSession();

        try {
            String page = startEnrollment(browser, email);
            assertEquals(0, accountCount(email));

            var accepted = submitEnrollmentCode(browser, page, enrollmentCode(page));
            assertEquals(303, accepted.statusCode());
            assertEquals("/login", redirectPath(accepted));
            assertEquals(Boolean.TRUE, database.queryForObject("""
                SELECT role = 'EXPOSANT'
                   AND totp_enrolled_at IS NOT NULL
                   AND email_verified_at IS NULL
                FROM user_account WHERE email = ?
                """, Boolean.class, email));
        } finally {
            database.update("DELETE FROM user_account WHERE email = ?", email);
        }
    }

    @Test
    void endsEnrollmentAfterFiveRejectedCodes() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        HttpClient browser = newBrowserSession();

        try {
            String page = startEnrollment(browser, email);
            for (int attempt = 1; attempt <= 4; attempt++) {
                var rejection = submitEnrollmentCode(browser, page, "invalid");
                assertEquals(400, rejection.statusCode());
                page = rejection.body();
            }

            assertEquals(429, submitEnrollmentCode(browser, page, "invalid").statusCode());
            var expired = get(browser, "/inscription/authentificateur");
            assertEquals(303, expired.statusCode());
            assertEquals("/inscription", redirectPath(expired));
            assertEquals(0, accountCount(email));
        } finally {
            database.update("DELETE FROM user_account WHERE email = ?", email);
        }
    }

    @Test
    void keepsExistingAccountWhenEnrollmentUsesItsAddress() throws Exception {
        UUID existingId = createApplicant();
        String email = existingId + "@example.test";
        HttpClient browser = newBrowserSession();

        try {
            String page = startEnrollment(browser, email);
            var duplicate = submitEnrollmentCode(browser, page, enrollmentCode(page));

            assertEquals(409, duplicate.statusCode());
            assertEquals(1, accountCount(email));
            assertEquals(existingId, database.queryForObject("""
                SELECT id FROM user_account WHERE email = ?
                """, UUID.class, email));
            assertEquals("fixture-unused", database.queryForObject("""
                SELECT password_hash FROM user_account WHERE id = ?
                """, String.class, existingId));
        } finally {
            database.update("DELETE FROM user_account WHERE email = ?", email);
        }
    }

    private String startEnrollment(HttpClient browser, String email) throws Exception {
        var form = get(browser, "/inscription");
        assertEquals(200, form.statusCode());

        var submitted = post(browser, "/inscription",
            "_csrf=" + encode(csrfToken(form.body()))
                + "&email=" + encode(email)
                + "&password=" + encode("Fixture-SoukPlace-17"));

        assertEquals(303, submitted.statusCode());
        assertEquals("/inscription/authentificateur", redirectPath(submitted));

        var setup = get(browser, "/inscription/authentificateur");
        assertEquals(200, setup.statusCode());
        assertTrue(setup.body().contains("data:image/png;base64,"));
        return setup.body();
    }

    private HttpResponse<String> submitEnrollmentCode(
            HttpClient browser, String page, String code) throws Exception {
        return post(browser, "/inscription/authentificateur",
            "_csrf=" + encode(csrfToken(page)) + "&code=" + encode(code));
    }

    private int accountCount(String email) {
        return database.queryForObject("""
            SELECT count(*) FROM user_account WHERE email = ?
            """, Integer.class, email);
    }

    private static String enrollmentCode(String page) throws Exception {
        var keyField = Pattern.compile("<code>([A-Z2-7]{32})</code>").matcher(page);
        assertTrue(keyField.find(), "La page doit contenir la clé de configuration manuelle.");

        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        byte[] secret = new byte[20];
        int bits = 0;
        int buffer = 0;
        int index = 0;

        for (char character : keyField.group(1).toCharArray()) {
            buffer = (buffer << 5) | alphabet.indexOf(character);
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                secret[index++] = (byte) (buffer >>> bits);
            }
        }

        return currentTotp(secret);
    }

    @Test
    @Transactional
    void submitsAndDisplaysAnApplicationForQrActivatedExhibitor() {
        UUID applicant = UUID.randomUUID();
        database.update("""
            INSERT INTO user_account (id, email, password_hash, totp_enrolled_at, role)
            VALUES (?, ?, 'fixture-unused', now(), 'EXPOSANT')
            """, applicant, applicant + "@example.test");
        Principal principal = () -> applicant + "@example.test";
        var csrf = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "fixture-token");
        var controller = new ExhibitorController(database);
        openApplicationsForTest();

        var empty = controller.dashboard(principal, csrf, null);
        assertEquals(200, empty.getStatusCode().value());
        assertNotNull(empty.getBody());
        assertTrue(empty.getBody().contains("value=\"B1\""));

        var submitted = controller.submit(principal, csrf, " Leila ", " Lampes ",
            "4", "B1", true);

        assertEquals(303, submitted.getStatusCode().value());
        assertEquals("/exposant?depot=ok", submitted.getHeaders().getFirst("Location"));
        var saved = database.queryForMap("""
            SELECT id, artisan_name, activity, requested_stand_code, assigned_stand_code
            FROM stand_application WHERE applicant_id = ?
            """, applicant);
        assertEquals("Leila", saved.get("artisan_name"));
        assertEquals("Lampes", saved.get("activity"));
        assertEquals("B1", saved.get("requested_stand_code"));
        assertNull(saved.get("assigned_stand_code"));

        var pending = controller.dashboard(principal, csrf, "ok").getBody();
        assertNotNull(pending);
        assertTrue(pending.contains("En attente"));
        assertTrue(pending.contains("approbation"));

        database.update("""
            UPDATE stand_application SET assigned_stand_code = 'B1' WHERE id = ?
            """, saved.get("id"));
        var assigned = controller.dashboard(principal, csrf, null).getBody();
        assertNotNull(assigned);
        assertTrue(assigned.contains("Stand B1"));

        database.update("""
            UPDATE stand_application SET assigned_stand_code = NULL, rejected_at = now()
            WHERE id = ?
            """, saved.get("id"));
        var rejected = controller.dashboard(principal, csrf, null).getBody();
        assertNotNull(rejected);
        assertTrue(rejected.contains("badge rejected"));
    }

    @Test
    @Transactional
    void rejectsInvalidAndIncompatibleExhibitorApplications() {
        UUID applicant = createApplicant();
        Principal principal = () -> applicant + "@example.test";
        var csrf = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "fixture-token");
        var controller = new ExhibitorController(database);
        openApplicationsForTest();

        assertEquals(400, controller.submit(principal, csrf,
            "Leila", "Lampes", "invalide", "B1", true).getStatusCode().value());
        assertEquals(400, controller.submit(principal, csrf,
            "Leila", "Lampes", "4", "b1", true).getStatusCode().value());
        assertEquals(409, controller.submit(principal, csrf,
            "Leila", "Lampes", "4", "A1", true).getStatusCode().value());

        database.update("""
            UPDATE market_edition
            SET deadline = (statement_timestamp() AT TIME ZONE 'Africa/Tunis')::date - 1
            WHERE id = 1
            """);
        var closed = controller.dashboard(principal, csrf, null).getBody();
        assertNotNull(closed);
        assertTrue(closed.contains("candidatures sont closes"));
        assertEquals(409, controller.submit(principal, csrf,
            "Leila", "Lampes", "4", "B1", true).getStatusCode().value());
        assertEquals(Integer.valueOf(0), database.queryForObject("""
            SELECT count(*) FROM stand_application WHERE applicant_id = ?
            """, Integer.class, applicant));
    }

    private void openApplicationsForTest() {
        database.update("""
            UPDATE market_edition
            SET deadline = (statement_timestamp() AT TIME ZONE 'Africa/Tunis')::date,
                starts_on = (statement_timestamp() AT TIME ZONE 'Africa/Tunis')::date + 1,
                ends_on = (statement_timestamp() AT TIME ZONE 'Africa/Tunis')::date + 2
            WHERE id = 1
            """);
    }

    @Test
    @Transactional
    void approvesAndReleasesTheRequestedStand() {
        UUID application = createApplication(createApplicant());
        database.update("""
            UPDATE stand_application SET requested_stand_code = 'B1' WHERE id = ?
            """, application);
        var controller = new AdminApplicationsController(database);
        var csrf = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "fixture-token");

        String pending = controller.dashboard(application, null, csrf).getBody();
        assertNotNull(pending);
        assertTrue(pending.contains("Approuver B1"));
        assertTrue(pending.contains("/admin/candidatures/refuser"));

        assertAdminDecision(controller.assign(application, "A2"), application, "unavailable");
        assertAdminDecision(controller.assign(application, "B1"), application, "assigned");
        assertEquals("B1", assignedStand(application));

        String assigned = controller.dashboard(application, "assigned", csrf).getBody();
        assertNotNull(assigned);
        assertTrue(assigned.contains("/admin/candidatures/liberer"));
        assertAdminDecision(controller.reject(application), application, "changed");
        assertAdminDecision(controller.release(application, "A2"), application, "changed");
        assertAdminDecision(controller.release(application, "B1"), application, "released");
        assertNull(assignedStand(application));
    }

    @Test
    @Transactional
    void rejectsAnApplicationAndPreventsLaterAssignment() {
        UUID application = createApplication(createApplicant());
        var controller = new AdminApplicationsController(database);
        var csrf = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "fixture-token");

        assertAdminDecision(controller.reject(application), application, "rejected");
        assertEquals(Boolean.TRUE, database.queryForObject("""
            SELECT rejected_at IS NOT NULL FROM stand_application WHERE id = ?
            """, Boolean.class, application));

        String rejected = controller.dashboard(application, "rejected", csrf).getBody();
        assertNotNull(rejected);
        assertTrue(rejected.contains("Candidature refus&eacute;e."));
        assertAdminDecision(controller.reject(application), application, "changed");
        assertAdminDecision(controller.assign(application, "B1"), application, "unavailable");
        assertNull(assignedStand(application));
    }

    @Test
    @Transactional
    void reportsAnOccupiedStandAsUnavailable() {
        UUID first = createApplication(createApplicant());
        UUID second = createApplication(createApplicant());
        var controller = new AdminApplicationsController(database);

        assertAdminDecision(controller.assign(first, "B1"), first, "assigned");
        assertAdminDecision(controller.assign(second, "B1"), second, "unavailable");
    }

    private String assignedStand(UUID application) {
        return database.queryForObject("""
            SELECT assigned_stand_code FROM stand_application WHERE id = ?
            """, String.class, application);
    }

    private static void assertAdminDecision(ResponseEntity<Void> response,
            UUID application, String result) {
        assertEquals(303, response.getStatusCode().value());
        assertEquals("/admin/candidatures?application=" + application + "&result=" + result,
            response.getHeaders().getFirst("Location"));
    }

    private UUID createApplicant() {
        UUID id = UUID.randomUUID();
        database.update("""
            INSERT INTO user_account (id, email, password_hash, email_verified_at)
            VALUES (?, ?, 'fixture-unused', now())
            """, id, id + "@example.test");
        return id;
    }

    private UUID createApplication(UUID applicant) {
        UUID id = UUID.randomUUID();
        database.update("""
            INSERT INTO stand_application
                (id, edition_id, applicant_id, artisan_name, activity,
                 minimum_area, electricity_required)
            VALUES (?, 1, ?, 'Leila', 'Lampes artisanales', 4, true)
            """, id, applicant);
        return id;
    }

    private static String currentFixtureTotp() throws Exception {
        return currentTotp(new byte[20]);
    }

    private static String currentTotp(byte[] secret) throws Exception {
        long step = Instant.now().getEpochSecond() / 30;
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(secret, "HmacSHA1"));
        byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
        int offset = hash[hash.length - 1] & 0x0f;
        int value = ByteBuffer.wrap(hash, offset, 4).getInt() & 0x7fffffff;
        return String.format(Locale.ROOT, "%06d", value % 1_000_000);
    }

    record StandView(String code, int area, boolean electricity) {}
}
