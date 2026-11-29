package tn.soukplace;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SoukPlacePostgresIT {
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:17");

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
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate database;

    @Test
    void publicApiReturnsTheTwelveStandsSeededByFlyway() {
        var response = http.getForEntity("/api/stands", StandView[].class);

        assertEquals(200, response.getStatusCode().value());
        StandView[] stands = assertNotNullBody(response.getBody());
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

    private static StandView[] assertNotNullBody(StandView[] body) {
        assertNotNull(body);
        return body;
    }

    record StandView(String code, int area, boolean electricity) {}
}
