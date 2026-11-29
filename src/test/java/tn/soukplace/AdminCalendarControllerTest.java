package tn.soukplace;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.csrf.DefaultCsrfToken;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AdminCalendarControllerTest {
    private final JdbcTemplate database = mock(JdbcTemplate.class);
    private final AdminCalendarController calendar = new AdminCalendarController(database);
    private final DefaultCsrfToken csrf =
        new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "fixture-token");

    @Test
    void rejectsAnEndDateBeforeTheStartDate() {
        var response = calendar.update("2027-05-22", "2027-05-21", "2027-05-15", csrf);

        assertEquals(400, response.getStatusCode().value());
        verifyNoInteractions(database);
    }

    @Test
    void rejectsAnApplicationDeadlineAfterTheStartDate() {
        var response = calendar.update("2027-05-22", "2027-05-23", "2027-05-24", csrf);

        assertEquals(400, response.getStatusCode().value());
        verifyNoInteractions(database);
    }
}
