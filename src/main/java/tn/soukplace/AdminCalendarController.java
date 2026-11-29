package tn.soukplace;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

@RestController
class AdminCalendarController {
    private static final String PAGE = "/admin/calendrier";
    private static final String HTML = "text/html;charset=UTF-8";

    private final JdbcTemplate database;

    AdminCalendarController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping(value = PAGE, produces = HTML)
    ResponseEntity<String> calendar(
            @RequestParam(name = "saved", required = false) String saved,
            CsrfToken csrf) {
        String feedback = "1".equals(saved)
            ? "<p role=\"status\">Calendrier enregistr&eacute;.</p>"
            : "";

        return page(HttpStatus.OK, currentDates(), csrf, feedback);
    }

    @PostMapping(value = PAGE, produces = HTML)
    ResponseEntity<String> update(
            @RequestParam("startsOn") String startsOn,
            @RequestParam("endsOn") String endsOn,
            @RequestParam("deadline") String deadline,
            CsrfToken csrf) {
        MarketDates dates;
        try {
            dates = new MarketDates(parseDate(startsOn), parseDate(endsOn), parseDate(deadline));
        } catch (DateTimeParseException error) {
            return page(HttpStatus.BAD_REQUEST, currentDates(), csrf,
                "<p role=\"alert\">Saisissez trois dates valides.</p>");
        }

        if (dates.endsOn().isBefore(dates.startsOn())
                || dates.deadline().isAfter(dates.startsOn())) {
            return page(HttpStatus.BAD_REQUEST, dates, csrf, """
                <p role="alert">La fin doit tomber le jour du d&eacute;but ou apr&egrave;s.
                La date limite doit tomber le jour du d&eacute;but ou avant.</p>
                """);
        }

        int updated = database.update("""
            UPDATE market_edition
            SET starts_on = ?, ends_on = ?, deadline = ?
            WHERE id = 1
            """, dates.startsOn(), dates.endsOn(), dates.deadline());

        if (updated != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Edition introuvable.");
        }

        return ResponseEntity.status(HttpStatus.SEE_OTHER)
            .header("Location", PAGE + "?saved=1")
            .build();
    }

    private static LocalDate parseDate(String value) {
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || value.startsWith("0000-")) {
            throw new DateTimeParseException("Date invalide", value, 0);
        }
        return LocalDate.parse(value);
    }

    private MarketDates currentDates() {
        return database.query("""
            SELECT starts_on, ends_on, deadline
            FROM market_edition
            WHERE id = 1
            """, (row, index) -> new MarketDates(
                row.getObject("starts_on", LocalDate.class),
                row.getObject("ends_on", LocalDate.class),
                row.getObject("deadline", LocalDate.class)))
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Edition introuvable."));
    }

    private static ResponseEntity<String> page(
            HttpStatus status, MarketDates dates, CsrfToken csrf, String feedback) {
        return ResponseEntity.status(status).header("Cache-Control", "no-store").body("""
            <!doctype html>
            <html lang="fr">
            <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Calendrier du march&eacute; | SoukPlace</title>
                <link rel="stylesheet" href="/style.css">
                <style>
                    .calendar-card {
                        max-width: 520px;
                        margin: 2rem auto;
                        padding: 1.5rem;
                        background: #fffdf7;
                        border: 1px solid #ddd6c8;
                        border-radius: 1rem;
                    }
                    .calendar-card h1 { font-size: clamp(2rem, 7vw, 3rem); }
                    .calendar-card form { display: grid; gap: .7rem; }
                    .calendar-card input[type="date"] {
                        min-width: 0;
                        padding: .65rem;
                        border: 1px solid #9a9d90;
                        border-radius: .5rem;
                        font: inherit;
                    }
                    .calendar-card .button { border: 0; cursor: pointer; }
                    .calendar-card [role="alert"] { color: #743520; }
                </style>
            </head>
            <body>
                <header>
                    <nav aria-label="Navigation principale">
                        <a class="brand" href="/">SoukPlace</a>
                        <a href="/admin">Administration</a>
                    </nav>
                </header>
                <main>
                    <section class="calendar-card" aria-labelledby="calendar-title">
                        <h1 id="calendar-title">Calendrier du march&eacute;</h1>
                        %s
                        <form method="post" action="/admin/calendrier">
                            <input type="hidden" name="%s" value="%s">

                            <label for="startsOn">D&eacute;but du march&eacute;</label>
                            <input id="startsOn" name="startsOn" type="date" value="%s" required>

                            <label for="endsOn">Fin du march&eacute;</label>
                            <input id="endsOn" name="endsOn" type="date" value="%s" required>

                            <label for="deadline">Date limite de candidature</label>
                            <input id="deadline" name="deadline" type="date" value="%s"
                                   aria-describedby="deadline-help" required>
                            <small id="deadline-help">Jour inclus, en heure de Tunis.</small>

                            <button class="button" type="submit">Enregistrer les dates</button>
                        </form>
                    </section>
                </main>
                <footer>SoukPlace &middot; March&eacute; artisanal</footer>
            </body>
            </html>
            """.formatted(feedback, HtmlUtils.htmlEscape(csrf.getParameterName()),
                HtmlUtils.htmlEscape(csrf.getToken()), dates.startsOn(),
                dates.endsOn(), dates.deadline()));
    }

    private record MarketDates(LocalDate startsOn, LocalDate endsOn, LocalDate deadline) {}
}
