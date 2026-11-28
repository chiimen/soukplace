package tn.soukplace;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MarketControllerTest {
    private final LocalDate deadline = LocalDate.of(2027, 5, 15);

    @Test void acceptsBeforeDeadline() {
        assertTrue(MarketController.acceptingOn(deadline.minusDays(1), deadline));
    }

    @Test void acceptsOnDeadline() {
        assertTrue(MarketController.acceptingOn(deadline, deadline));
    }

    @Test void closesAfterDeadline() {
        assertFalse(MarketController.acceptingOn(deadline.plusDays(1), deadline));
    }
}
