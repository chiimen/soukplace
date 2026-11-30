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
            SELECT starts_on, ends_on, deadline
            FROM market_edition
            WHERE id = 1
            """, (row, index) -> {
            LocalDate deadline = row.getObject("deadline", LocalDate.class);
            return new Market(
                row.getObject("starts_on", LocalDate.class),
                row.getObject("ends_on", LocalDate.class),
                deadline,
                acceptingOn(LocalDate.now(TUNIS), deadline));
        });
    }

    static boolean acceptingOn(LocalDate today, LocalDate deadline) {
        return !today.isAfter(deadline);
    }

    @GetMapping("/api/stands")
    List<Stand> stands() {
        return database.query("""
            SELECT s.code, s.area, s.electricity, a.artisan_name
            FROM stand s
            LEFT JOIN stand_application a
              ON a.edition_id = s.edition_id
             AND a.assigned_stand_code = s.code
            WHERE s.edition_id = 1
            ORDER BY s.code
            """, (row, index) -> new Stand(
                row.getString("code"),
                row.getInt("area"),
                row.getBoolean("electricity"),
                row.getString("artisan_name")));
    }

    record Market(LocalDate startsOn, LocalDate endsOn, LocalDate deadline, boolean open) {}

    record Stand(String code, int area, boolean electricity, String artisanName) {}
}