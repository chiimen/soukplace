package tn.soukplace;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

@Controller
class ExhibitorMfaController {
    private static final String PATH = "/exposant/mfa";
    private static final String HTML = "text/html;charset=UTF-8";
    private static final String PENDING = ExhibitorMfaController.class.getName();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Object enrollmentLock = new Object();
    private final JdbcTemplate database;
    private final TransactionTemplate transactions;
    private final AdminMfaController totp;

    ExhibitorMfaController(JdbcTemplate database, TransactionTemplate transactions,
            AdminMfaController totp) {
        this.database = database;
        this.transactions = transactions;
        this.totp = totp;
    }

    @GetMapping(value = PATH, produces = HTML)
    ResponseEntity<String> challenge(Authentication auth, HttpSession session, CsrfToken csrf) {
        return show(auth, session, csrf, HttpStatus.OK, "");
    }

    @PostMapping(value = PATH, produces = HTML)
    ResponseEntity<String> verify(@RequestParam("code") String code, Authentication auth,
            HttpServletRequest request, HttpServletResponse response, CsrfToken csrf) {
        HttpSession session = request.getSession();
        if (!totp.mfaConfigured()) {
            return unavailable();
        }

        Pending pending = pending(session, auth.getName());
        Outcome outcome = transactions.execute(
            status -> check(auth.getName(), code, pending));

        if (outcome == Outcome.LOCKED) {
            return show(auth, session, csrf, HttpStatus.TOO_MANY_REQUESTS,
                "Trop de tentatives. Réessayez dans quelques minutes.");
        }
        if (outcome != Outcome.ACCEPTED) {
            return show(auth, session, csrf, HttpStatus.BAD_REQUEST,
                "Code incorrect, expiré ou déjà utilisé.");
        }

        session.removeAttribute(PENDING);
        var elevated = UsernamePasswordAuthenticationToken.authenticated(
            auth.getPrincipal(), null, List.of(new SimpleGrantedAuthority("ROLE_EXPOSANT")));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(elevated);
        request.changeSessionId();
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);

        return ResponseEntity.status(HttpStatus.SEE_OTHER)
            .location(URI.create(request.getContextPath() + "/exposant"))
            .cacheControl(CacheControl.noStore())
            .build();
    }

    private Outcome check(String email, String code, Pending pending) {
        var accounts = database.query("""
            SELECT id FROM user_account
            WHERE email = ? AND role = 'EXPOSANT'
              AND (email_verified_at IS NOT NULL OR totp_enrolled_at IS NOT NULL)
            FOR UPDATE
            """, (row, index) -> row.getObject("id", UUID.class), email);
        if (accounts.isEmpty()) {
            return Outcome.INVALID;
        }
        UUID id = accounts.get(0);
        var rows = database.query("""
            SELECT encrypted_secret, last_used_step, failed_attempts,
                   locked_until IS NOT NULL AS had_lock,
                   COALESCE(locked_until > clock_timestamp(), false) AS locked
            FROM exhibitor_totp WHERE user_id = ? FOR UPDATE
            """, (row, index) -> new Settings(row.getBytes("encrypted_secret"),
                row.getLong("last_used_step"), row.getInt("failed_attempts"),
                row.getBoolean("had_lock"), row.getBoolean("locked")), id);

        long step = Instant.now().getEpochSecond() / 30;
        if (rows.isEmpty()) {
            if (pending == null || !Instant.now().isBefore(pending.expires)) {
                return Outcome.INVALID;
            }
            if (pending.attempts >= 5) {
                return Outcome.LOCKED;
            }
            long matched = AdminMfaController.matchingStep(pending.secret, code, step, null);
            if (matched < 0) {
                pending.attempts++;
                return pending.attempts >= 5 ? Outcome.LOCKED : Outcome.INVALID;
            }

            database.update("""
                INSERT INTO exhibitor_totp (user_id, encrypted_secret, verified_at, last_used_step)
                VALUES (?, ?, now(), ?)
                """, id, totp.encrypt(pending.secret), matched);
            return Outcome.ACCEPTED;
        }

        Settings settings = rows.get(0);
        if (settings.locked) {
            return Outcome.LOCKED;
        }

        long matched = AdminMfaController.matchingStep(
            totp.decrypt(settings.secret), code, step, settings.lastStep);
        if (matched < 0) {
            int failures = settings.hadLock ? 1 : settings.failures + 1;
            database.update("""
                UPDATE exhibitor_totp
                SET failed_attempts = ?,
                    locked_until = CASE WHEN ? >= 5
                        THEN clock_timestamp() + interval '5 minutes' ELSE NULL END
                WHERE user_id = ?
                """, failures, failures, id);
            return failures >= 5 ? Outcome.LOCKED : Outcome.INVALID;
        }

        database.update("""
            UPDATE exhibitor_totp SET last_used_step = ?, failed_attempts = 0, locked_until = NULL
            WHERE user_id = ?
            """, matched, id);
        return Outcome.ACCEPTED;
    }

    private ResponseEntity<String> show(Authentication auth, HttpSession session,
            CsrfToken csrf, HttpStatus status, String message) {
        if (!totp.mfaConfigured()) {
            return unavailable();
        }
        String email = auth.getName();
        boolean enrolled = Boolean.TRUE.equals(database.queryForObject("""
            SELECT EXISTS (
                SELECT 1 FROM exhibitor_totp t JOIN user_account u ON u.id = t.user_id
                WHERE u.email = ? AND u.role = 'EXPOSANT'
            )
            """, Boolean.class, email));

        String setup = "";
        if (!enrolled) {
            Pending pending = getOrCreateEnrollment(session, email);
            String secret = ExhibitorEnrollmentController.base32(pending.secret);
            String label = UriUtils.encodePathSegment("SoukPlace:" + email, StandardCharsets.UTF_8);
            String uri = "otpauth://totp/" + label + "?secret=" + secret
                + "&issuer=SoukPlace&algorithm=SHA1&digits=6&period=30";
            String image = Base64.getEncoder().encodeToString(TotpQrCode.png(uri));
            setup = """
                <p>Scannez le QR code dans votre application d’authentification.</p>
                <img src="data:image/png;base64,%s" width="256" height="256"
                     alt="QR code SoukPlace">
                <details><summary>Saisir la clé manuellement</summary><code>%s</code></details>
                """.formatted(image, secret);
        }

        String feedback = message.isEmpty() ? "" :
            "<p role=\"alert\">" + HtmlUtils.htmlEscape(message) + "</p>";
        return ExhibitorEnrollmentController.page(status, """
            %s
            %s
            <form method="post" action="/exposant/mfa">
                <input type="hidden" name="%s" value="%s">
                <label for="code">Code à six chiffres</label>
                <input id="code" name="code" type="text" inputmode="numeric"
                       autocomplete="one-time-code" pattern="[0-9]{6}" maxlength="6" required>
                <button class="button" type="submit">Vérifier le code</button>
            </form>
            """.formatted(feedback, setup, HtmlUtils.htmlEscape(csrf.getParameterName()),
                HtmlUtils.htmlEscape(csrf.getToken())));
    }

    private static ResponseEntity<String> unavailable() {
        return ExhibitorEnrollmentController.page(HttpStatus.SERVICE_UNAVAILABLE,
            "<p role=\"alert\">La configuration de l’authentificateur est indisponible.</p>");
    }

    private Pending getOrCreateEnrollment(HttpSession session, String email) {
        synchronized (enrollmentLock) {
            Pending enrollment = pending(session, email);
            Instant now = Instant.now();
            if (enrollment == null || !now.isBefore(enrollment.expires)) {
                byte[] secret = new byte[20];
                RANDOM.nextBytes(secret);
                enrollment = new Pending(email, secret, now.plusSeconds(600));
                session.setAttribute(PENDING, enrollment);
            }
            return enrollment;
        }
    }

    private static Pending pending(HttpSession session, String email) {
        Object value = session.getAttribute(PENDING);
        return value instanceof Pending pending && pending.email.equals(email) ? pending : null;
    }

    private enum Outcome { ACCEPTED, INVALID, LOCKED }

    private static final class Settings {
        private final byte[] secret;
        private final long lastStep;
        private final int failures;
        private final boolean hadLock;
        private final boolean locked;

        Settings(byte[] secret, long lastStep, int failures, boolean hadLock, boolean locked) {
            this.secret = secret;
            this.lastStep = lastStep;
            this.failures = failures;
            this.hadLock = hadLock;
            this.locked = locked;
        }
    }

    private static final class Pending {
        private final String email;
        private final byte[] secret;
        private final Instant expires;
        private int attempts;

        Pending(String email, byte[] secret, Instant expires) {
            this.email = email;
            this.secret = secret;
            this.expires = expires;
        }
    }
}
