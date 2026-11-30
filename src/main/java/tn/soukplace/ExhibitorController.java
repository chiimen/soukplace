package tn.soukplace;

import java.security.Principal;
import java.util.UUID;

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
class ExhibitorController {
    private static final String HTML = "text/html;charset=UTF-8";

    private final JdbcTemplate database;

    ExhibitorController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping(value = "/exposant", produces = HTML)
    ResponseEntity<String> dashboard(
            Principal principal,
            CsrfToken csrf,
            @RequestParam(name = "depot", required = false) String submitted) {
        String feedback = "ok".equals(submitted)
            ? "<p role=\"status\">Candidature envoy&eacute;e pour approbation.</p>"
            : "";

        return render(principal, csrf, HttpStatus.OK, feedback);
    }

    @PostMapping(value = "/exposant", produces = HTML)
    ResponseEntity<String> submit(
            Principal principal,
            CsrfToken csrf,
            @RequestParam("artisanName") String artisanName,
            @RequestParam("activity") String activity,
            @RequestParam("minimumArea") String minimumArea,
            @RequestParam("standCode") String standCode,
            @RequestParam(name = "electricityRequired", defaultValue = "false")
                boolean electricityRequired) {
        String name = artisanName.strip();
        String craft = activity.strip();
        int area;

        try {
            area = Integer.parseInt(minimumArea.strip());
        } catch (NumberFormatException error) {
            area = 0;
        }

        if (name.isEmpty() || name.length() > 120 || craft.isEmpty()
                || craft.length() > 160 || area < 1 || !standCode.matches("[A-Z0-9]{1,10}")) {
            return render(principal, csrf, HttpStatus.BAD_REQUEST, """
                <p role="alert">V&eacute;rifiez le nom public, l&rsquo;activit&eacute;,
                la surface minimale et le stand demand&eacute;.</p>
                """);
        }

        int inserted = database.update("""
            INSERT INTO stand_application
                (id, edition_id, applicant_id, artisan_name, activity,
                 minimum_area, electricity_required, requested_stand_code)
            SELECT ?, s.edition_id, u.id, ?, ?, ?, ?, s.code
            FROM stand s
            JOIN market_edition e ON e.id = s.edition_id
            JOIN user_account u ON u.email = ?
            WHERE s.edition_id = 1
              AND s.code = ?
              AND s.area >= ?
              AND (NOT ? OR s.electricity)
              AND u.role = 'EXPOSANT'
              AND (u.email_verified_at IS NOT NULL OR u.totp_enrolled_at IS NOT NULL)
              AND e.deadline >= (statement_timestamp() AT TIME ZONE 'Africa/Tunis')::date
              AND NOT EXISTS (
                  SELECT 1
                  FROM stand_application a
                  WHERE a.edition_id = s.edition_id
                    AND a.assigned_stand_code = s.code
              )
            """, UUID.randomUUID(), name, craft, area, electricityRequired,
            principal.getName(), standCode, area, electricityRequired);

        if (inserted != 1) {
            return render(principal, csrf, HttpStatus.CONFLICT, """
                <p role="alert">V&eacute;rifiez que les candidatures sont ouvertes
                et que le stand est toujours libre et compatible avec vos besoins.</p>
                """);
        }

        return ResponseEntity.status(HttpStatus.SEE_OTHER)
            .header("Location", "/exposant?depot=ok")
            .header("Cache-Control", "no-store")
            .build();
    }

    private ResponseEntity<String> render(
            Principal principal, CsrfToken csrf, HttpStatus status, String feedback) {
        String csrfField = """
            <input type="hidden" name="%s" value="%s">
            """.formatted(escape(csrf.getParameterName()), escape(csrf.getToken()));

        return ResponseEntity.status(status)
            .header("Cache-Control", "no-store")
            .body("""
                <!doctype html>
                <html lang="fr">
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>Espace exposant | SoukPlace</title>
                    <link rel="stylesheet" href="/style.css">
                    <style>
                        .account-actions { display: flex; flex-wrap: wrap;
                            align-items: center; gap: .75rem; }
                        .account-email { overflow-wrap: anywhere; }
                        .application-grid { display: grid; gap: 1rem;
                            grid-template-columns: repeat(2, minmax(0, 1fr)); }
                        .application-card { min-width: 0; padding: 1.5rem;
                            border: 1px solid #ddd6c8; border-radius: 1rem;
                            background: #fffdf7; }
                        .application-card h2 { margin-top: 0;
                            font-size: clamp(1.8rem, 4vw, 2.5rem); }
                        .application-form { display: grid; gap: .75rem; }
                        .application-form label { font-weight: 650; }
                        .application-form input:not([type="hidden"]):not([type="checkbox"]),
                        .application-form select { min-width: 0; margin: 0; padding: .65rem;
                            border: 1px solid #9a9d90; border-radius: .5rem; font: inherit; }
                        button.button { border: 0; cursor: pointer; }
                        .application-list { list-style: none; margin: 0; padding: 0; }
                        .application-item { display: grid; gap: .35rem; padding: .85rem 0;
                            border-bottom: 1px solid #ddd6c8; overflow-wrap: anywhere; }
                        .badge { justify-self: start; padding: .2rem .65rem;
                            border-radius: 1rem; font-weight: 700; }
                        .pending { background: #fff0d7; color: #694313; }
                        .assigned { background: #dcebdd; color: #24492c; }
                        .rejected { background: #f9e5dc; color: #743520; }
                        [role="alert"] { color: #743520; }
                        @media (max-width: 720px) {
                            .application-grid { grid-template-columns: 1fr; }
                        }
                    </style>
                </head>
                <body>
                    <header>
                        <nav aria-label="Navigation principale">
                            <a class="brand" href="/">
                                <img class="brand-logo" src="/logo-soukplace.png"
                                     alt="SoukPlace &mdash; Accueil">
                            </a>
                            <div class="account-actions">
                                <a href="/#plan">Plan du march&eacute;</a>
                                <form method="post" action="/logout">
                                    %s
                                    <button class="button" type="submit">Se d&eacute;connecter</button>
                                </form>
                            </div>
                        </nav>
                    </header>
                    <main>
                        <section class="hero" aria-labelledby="account-title">
                            <div>
                                <p class="eyebrow">March&eacute; artisanal</p>
                                <h1 id="account-title">Espace exposant</h1>
                            </div>
                            <aside aria-label="Mon compte">
                                <dl>
                                    <dt>Compte connect&eacute;</dt>
                                    <dd class="account-email">%s</dd>
                                </dl>
                            </aside>
                        </section>
                        %s
                        <div class="application-grid">
                            <section class="application-card" aria-labelledby="request-title">
                                <h2 id="request-title">Demander un stand</h2>
                                %s
                            </section>
                            <section class="application-card" aria-labelledby="applications-title">
                                <h2 id="applications-title">Mes candidatures</h2>
                                %s
                            </section>
                        </div>
                    </main>
                    <footer>SoukPlace &middot; March&eacute; artisanal</footer>
                </body>
                </html>
                """.formatted(csrfField, escape(principal.getName()), feedback,
                    applicationForm(csrfField), applicationList(principal.getName())));
    }

    private String applicationForm(String csrfField) {
        Boolean open = database.queryForObject("""
            SELECT EXISTS (
                SELECT 1 FROM market_edition
                WHERE id = 1
                  AND deadline >= (statement_timestamp() AT TIME ZONE 'Africa/Tunis')::date
            )
            """, Boolean.class);

        if (!Boolean.TRUE.equals(open)) {
            return "<p>Les candidatures sont closes pour cette &eacute;dition.</p>";
        }

        var stands = database.query("""
            SELECT s.code, s.area, s.electricity
            FROM stand s
            WHERE s.edition_id = 1
              AND NOT EXISTS (
                  SELECT 1
                  FROM stand_application a
                  WHERE a.edition_id = s.edition_id
                    AND a.assigned_stand_code = s.code
              )
            ORDER BY s.code
            """, (row, index) -> new Stand(
                row.getString("code"), row.getInt("area"), row.getBoolean("electricity")));

        if (stands.isEmpty()) {
            return "<p>Aucun stand libre pour le moment.</p>";
        }

        StringBuilder options = new StringBuilder("<option value=\"\">Choisir un stand</option>");
        for (Stand stand : stands) {
            options.append("""
                <option value="%s">%s &mdash; %d m&sup2; &middot; %s</option>
                """.formatted(escape(stand.code()), escape(stand.code()), stand.area(),
                    stand.electricity() ? "Avec prise" : "Sans prise"));
        }

        return """
            <form class="application-form" method="post" action="/exposant">
                %s
                <label for="artisanName">Nom public de l&rsquo;artisan</label>
                <input id="artisanName" name="artisanName" maxlength="120"
                       aria-describedby="public-name-help" required>
                <small id="public-name-help">
                    Ce nom appara&icirc;tra sur le plan public apr&egrave;s attribution.
                </small>

                <label for="activity">Activit&eacute;</label>
                <input id="activity" name="activity" maxlength="160" required>

                <label for="minimumArea">Surface minimale (m&sup2;)</label>
                <input id="minimumArea" name="minimumArea" type="number"
                       min="1" step="1" required>

                <label>
                    <input type="checkbox" name="electricityRequired" value="true">
                    Prise &eacute;lectrique n&eacute;cessaire
                </label>

                <label for="standCode">Stand souhait&eacute;</label>
                <select id="standCode" name="standCode" required>%s</select>

                <button class="button" type="submit">Envoyer ma candidature</button>
            </form>
            """.formatted(csrfField, options);
    }

    private String applicationList(String email) {
        var applications = database.query("""
            SELECT a.artisan_name, a.activity, a.requested_stand_code, a.assigned_stand_code,
                   a.rejected_at IS NOT NULL AS rejected
            FROM stand_application a
            JOIN user_account u ON u.id = a.applicant_id
            WHERE u.email = ? AND a.edition_id = 1
            ORDER BY a.created_at DESC, a.id
            """, (row, index) -> new Application(
                row.getString("artisan_name"),
                row.getString("activity"),
                row.getString("requested_stand_code"),
                row.getString("assigned_stand_code"), row.getBoolean("rejected")), email);

        if (applications.isEmpty()) {
            return "<p>Vous n&rsquo;avez encore d&eacute;pos&eacute; aucune candidature.</p>";
        }

        StringBuilder items = new StringBuilder();
        for (Application application : applications) {
            String badge = "En attente";
            String badgeClass = "pending";
            if (application.rejected()) {
                badge = "Refus&eacute;e";
                badgeClass = "rejected";
            } else if (application.assignedStand() != null) {
                badge = "Stand " + escape(application.assignedStand());
                badgeClass = "assigned";
            }
            String requested = application.requestedStand() == null
                ? ""
                : "<small>Stand demand&eacute; "
                    + escape(application.requestedStand()) + "</small>";

            items.append("""
                <li class="application-item">
                    <strong>%s</strong>
                    <span>%s</span>
                    %s
                    <span class="badge %s">%s</span>
                </li>
                """.formatted(escape(application.artisanName()), escape(application.activity()),
                    requested, badgeClass, badge));
        }

        return "<ul class=\"application-list\">" + items + "</ul>";
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value);
    }

    private record Stand(String code, int area, boolean electricity) {}

    private record Application(String artisanName, String activity, String requestedStand,
            String assignedStand, boolean rejected) {}
}