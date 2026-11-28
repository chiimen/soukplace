package tn.soukplace;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MarketController {
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private final JdbcTemplate database;

    MarketController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping("/api/market")
    Market market() {
        return database.queryForObject("""
            select starts_on, ends_on, deadline from market_edition where id = 1
            """, (row, index) -> {
            LocalDate deadline = row.getObject("deadline", LocalDate.class);
            return new Market(row.getObject("starts_on", LocalDate.class),
                row.getObject("ends_on", LocalDate.class), deadline,
                acceptingOn(LocalDate.now(TUNIS), deadline));
        });
    }

    static boolean acceptingOn(LocalDate today, LocalDate deadline) {
        return !today.isAfter(deadline);
    }

    @GetMapping("/api/stands")
    List<Stand> stands() {
        return database.query("""
            select code, area, electricity from stand where edition_id = 1 order by code
            """, (row, index) -> new Stand(row.getString("code"), row.getInt("area"),
                row.getBoolean("electricity")));
    }

    record Market(LocalDate startsOn, LocalDate endsOn, LocalDate deadline, boolean open) {}
    record Stand(String code, int area, boolean electricity) {}
}
