package tn.soukplace;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

@RestController
class AdminApplicationsController {
    private static final String PAGE = "/admin/candidatures";
    private static final String HTML = "text/html;charset=UTF-8";

    private final JdbcTemplate database;

    AdminApplicationsController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping(value = PAGE, produces = HTML)
    ResponseEntity<String> dashboard(
            @RequestParam(name = "application", required = false) UUID application,
            @RequestParam(name = "result", required = false) String result,
            CsrfToken csrf) {
        List<Application> applications = database.query("""
            SELECT id, artisan_name, activity, minimum_area, electricity_required,
                   requested_stand_code, assigned_stand_code, rejected_at IS NOT NULL AS rejected
            FROM stand_application
            WHERE edition_id = 1
            ORDER BY created_at DESC, id
            """, (row, index) -> new Application(
                row.getObject("id", UUID.class),
                row.getString("artisan_name"),
                row.getString("activity"),
                row.getInt("minimum_area"),
                row.getBoolean("electricity_required"),
                row.getString("requested_stand_code"),
                row.getString("assigned_stand_code"),
                row.getBoolean("rejected")));

        Application selected = applications.stream()
            .filter(item -> item.id().equals(application))
            .findFirst()
            .orElse(null);

        StringBuilder options = new StringBuilder(
            "<option value=\"\">Choisir une candidature</option>");
        for (Application item : applications) {
            options.append("""
                <option value="%s"%s>%s &mdash; %s</option>
                """.formatted(item.id(), item.equals(selected) ? " selected" : "",
                    escape(item.artisan()), escape(item.activity())));
        }

        List<Stand> stands = database.query("""
            SELECT s.code, s.area, s.electricity, a.id AS occupant
            FROM stand s
            LEFT JOIN stand_application a
              ON a.edition_id = s.edition_id AND a.assigned_stand_code = s.code
            WHERE s.edition_id = 1
            ORDER BY s.code
            """, (row, index) -> new Stand(
                row.getString("code"),
                row.getInt("area"),
                row.getBoolean("electricity"),
                row.getObject("occupant", UUID.class)));

        String csrfField = """
            <input type="hidden" name="%s" value="%s">
            """.formatted(escape(csrf.getParameterName()), escape(csrf.getToken()));

        StringBuilder tiles = new StringBuilder();
        for (Stand stand : stands) {
            boolean compatible = selected != null && selected.assignedStand() == null
                && !selected.rejected()
                && (selected.requestedStand() == null || stand.code().equals(selected.requestedStand()))
                && stand.occupant() == null && stand.area() >= selected.minimumArea()
                && (!selected.electricityRequired() || stand.electricity());

            String state = compatible ? "Compatible"
                : stand.occupant() == null ? "Libre" : "Attribu&eacute;";

            String action = compatible ? """
                <form method="post" action="/admin/candidatures/attribuer">
                    %s
                    <input type="hidden" name="application" value="%s">
                    <input type="hidden" name="stand" value="%s">
                    <button class="button" type="submit">%s %s</button>
                </form>
                """.formatted(csrfField, selected.id(), escape(stand.code()),
                    selected.requestedStand() == null ? "Attribuer" : "Approuver",
                    escape(stand.code())) : "";

            tiles.append("""
                <article class="stand-tile%s">
                    <h3>%s</h3>
                    <p>%d m&sup2; &middot; %s</p>
                    <p><strong>%s</strong></p>
                    %s
                </article>
                """.formatted(compatible ? " compatible" : "", escape(stand.code()),
                    stand.area(), stand.electricity() ? "Avec prise" : "Sans prise",
                    state, action));
        }

        String criteria = selected == null
            ? "<p>S&eacute;lectionnez une candidature pour voir les stands compatibles.</p>"
            : "<p>Surface minimale : %d m&sup2; &middot; %s</p>".formatted(
                selected.minimumArea(),
                selected.electricityRequired() ? "Prise n&eacute;cessaire" : "Prise facultative");

        if (selected != null && selected.requestedStand() != null) {
            criteria += "<p>Stand demand&eacute; <strong>" + escape(selected.requestedStand())
                + "</strong></p>";
        }

        String rejection = "";
        if (selected != null && selected.rejected()) {
            rejection = "<p>Candidature refus&eacute;e.</p>";
        } else if (selected != null && selected.assignedStand() == null) {
            rejection = """
                <form method="post" action="/admin/candidatures/refuser">
                    %s
                    <input type="hidden" name="application" value="%s">
                    <button class="button" type="submit">Refuser la candidature</button>
                </form>
                """.formatted(csrfField, selected.id());
        }

        String release = selected != null && selected.assignedStand() != null ? """
            <form method="post" action="/admin/candidatures/liberer">
                %s
                <input type="hidden" name="application" value="%s">
                <input type="hidden" name="stand" value="%s">
                <button class="button" type="submit">Lib&eacute;rer %s</button>
            </form>
            """.formatted(csrfField, selected.id(), escape(selected.assignedStand()),
                escape(selected.assignedStand())) : "";

        String feedback = switch (result == null ? "" : result) {
            case "assigned" -> "<p role=\"status\">Stand attribu&eacute;.</p>";
            case "rejected" -> "<p role=\"status\">Candidature refus&eacute;e.</p>";
            case "released" -> "<p role=\"status\">Stand lib&eacute;r&eacute;.</p>";
            case "unavailable" -> """
                <p role="alert">Attribution impossible. Le stand est occup&eacute;
                ou ne correspond plus &agrave; la demande.</p>
                """;
            case "changed" -> "<p role=\"alert\">La candidature a d&eacute;j&agrave; chang&eacute;.</p>";
            default -> "";
        };

        return ResponseEntity.ok().header("Cache-Control", "no-store").body("""
            <!doctype html>
            <html lang="fr">
            <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Attribution des stands | SoukPlace</title>
                <link rel="stylesheet" href="/style.css">
                <style>
                    .admin-title { font-size: clamp(2rem, 7vw, 4rem); }
                    .selection { padding: 1.25rem; background: #fffdf7;
                        border: 1px solid #ddd6c8; border-radius: 1rem; }
                    .selection form { display: flex; flex-wrap: wrap;
                        align-items: center; gap: .5rem; }
                    .selection select { max-width: 100%%; margin: 0; }
                    .stand-grid { display: grid; gap: .75rem;
                        grid-template-columns: repeat(auto-fit, minmax(145px, 1fr)); }
                    .stand-tile { padding: 1rem; border: 1px solid #ddd6c8;
                        border-radius: .75rem; background: #fffdf7; }
                    .stand-tile h3, .stand-tile p { margin: 0 0 .4rem; }
                    .stand-tile.compatible { background: #e1ebde; border-color: #4d7457; }
                    button.button { border: 0; font: inherit; font-weight: 700; cursor: pointer; }
                    [role="alert"] { color: #743520; }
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
                    <h1 class="admin-title">Attribution des stands</h1>
                    %s
                    <section class="selection" aria-label="Choix de candidature">
                        <form method="get" action="/admin/candidatures">
                            <label for="application">Candidature</label>
                            <select id="application" name="application" required>%s</select>
                            <button class="button" type="submit">Voir les stands</button>
                        </form>
                        %s
                        %s
                        %s
                    </section>
                    <h2>Plan du march&eacute;</h2>
                    <div class="stand-grid">%s</div>
                </main>
                <footer>SoukPlace &middot; March&eacute; artisanal</footer>
            </body>
            </html>
            """.formatted(feedback, options, criteria, release, rejection, tiles));
    }

    @PostMapping(PAGE + "/attribuer")
    ResponseEntity<Void> assign(
            @RequestParam("application") UUID application,
            @RequestParam("stand") String stand) {
        try {
            int changed = database.update("""
                UPDATE stand_application a
                SET assigned_stand_code = s.code
                FROM stand s
                WHERE a.id = ? AND a.edition_id = 1
                  AND a.assigned_stand_code IS NULL AND a.rejected_at IS NULL
                  AND s.edition_id = a.edition_id AND s.code = ?
                  AND (a.requested_stand_code IS NULL OR a.requested_stand_code = s.code)
                  AND s.area >= a.minimum_area
                  AND (NOT a.electricity_required OR s.electricity)
                """, application, stand);
            return redirect(application, changed == 1 ? "assigned" : "unavailable");
        } catch (DuplicateKeyException error) {
            return redirect(application, "unavailable");
        }
    }

    @PostMapping(PAGE + "/refuser")
    ResponseEntity<Void> reject(@RequestParam("application") UUID application) {
        int changed = database.update("""
            UPDATE stand_application
            SET rejected_at = now()
            WHERE id = ? AND edition_id = 1
              AND assigned_stand_code IS NULL AND rejected_at IS NULL
            """, application);
        return redirect(application, changed == 1 ? "rejected" : "changed");
    }

    @PostMapping(PAGE + "/liberer")
    ResponseEntity<Void> release(
            @RequestParam("application") UUID application,
            @RequestParam("stand") String stand) {
        int changed = database.update("""
            UPDATE stand_application
            SET assigned_stand_code = NULL
            WHERE id = ? AND edition_id = 1 AND assigned_stand_code = ?
            """, application, stand);
        return redirect(application, changed == 1 ? "released" : "changed");
    }

    private static ResponseEntity<Void> redirect(UUID application, String result) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
            .header("Location", PAGE + "?application=" + application + "&result=" + result)
            .build();
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value);
    }

    private record Application(UUID id, String artisan, String activity, int minimumArea,
            boolean electricityRequired, String requestedStand, String assignedStand, boolean rejected) {}

    private record Stand(String code, int area, boolean electricity, UUID occupant) {}
}
