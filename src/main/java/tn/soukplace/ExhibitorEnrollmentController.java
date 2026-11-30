package tn.soukplace;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import jakarta.servlet.http.HttpSession;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

@Controller
class ExhibitorEnrollmentController {
    private static final String PATH = "/inscription/authentificateur";
    private static final String HTML = "text/html;charset=UTF-8";
    private static final String SESSION_KEY = ExhibitorEnrollmentController.class.getName();
    private static final Pattern CODE = Pattern.compile("[0-9]{6}");
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;

    ExhibitorEnrollmentController(JdbcTemplate database, PasswordEncoder passwords) {
        this.database = database;
        this.passwords = passwords;
    }

    ResponseEntity<String> start(String email, String password, HttpSession session) {
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        if (!isValidEmail(normalized)
                || password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new org.springframework.web.server.ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Adresse e-mail ou mot de passe invalide.");
        }

        byte[] secret = new byte[20];
        RANDOM.nextBytes(secret);
        session.setAttribute(SESSION_KEY, new Enrollment(
            normalized, passwords.encode(password), secret, Instant.now().plusSeconds(600)));

        return redirect(PATH);
    }

    @GetMapping(value = PATH, produces = HTML)
    ResponseEntity<String> show(HttpSession session, CsrfToken csrf) {
        Enrollment enrollment = pending(session);
        return enrollment == null
            ? redirect("/inscription")
            : form(enrollment, csrf, HttpStatus.OK, "");
    }

    @PostMapping(value = PATH, produces = HTML)
    ResponseEntity<String> confirm(@RequestParam("code") String code,
            HttpSession session, CsrfToken csrf) {
        Enrollment enrollment = pending(session);
        if (enrollment == null) {
            return redirect("/inscription");
        }

        synchronized (enrollment) {
            if (pending(session) != enrollment) {
                return redirect("/inscription");
            }

            if (!validCode(enrollment.secret, code, Instant.now())) {
                enrollment.attempts++;
                if (enrollment.attempts >= 5) {
                    session.removeAttribute(SESSION_KEY);
                    return page(HttpStatus.TOO_MANY_REQUESTS, """
                        <p role="alert">Trop de codes incorrects.</p>
                        <a class="button" href="/inscription">Recommencer l’inscription</a>
                        """);
                }
                return form(enrollment, csrf, HttpStatus.BAD_REQUEST,
                    "<p role=\"alert\">Code incorrect. Vérifiez le code actuel et réessayez.</p>");
            }

            int created = database.update("""
                INSERT INTO user_account (id, email, password_hash, role, totp_enrolled_at)
                VALUES (?, ?, ?, 'EXPOSANT', now())
                ON CONFLICT (email) DO NOTHING
                """, UUID.randomUUID(), enrollment.email, enrollment.passwordHash);

            session.removeAttribute(SESSION_KEY);
            if (created == 0) {
                return page(HttpStatus.CONFLICT, """
                    <p role="alert">Cette inscription n’a pas pu être finalisée.</p>
                    <a class="button" href="/login">Aller à la connexion</a>
                    """);
            }
            return redirect("/login");
        }
    }

    static boolean isValidEmail(String email) {
        if (email.length() > 254) {
            return false;
        }

        int separator = email.indexOf('@');
        if (separator < 1 || separator != email.lastIndexOf('@')) {
            return false;
        }

        int domainDot = email.indexOf('.', separator + 2);
        if (domainDot < 0 || domainDot == email.length() - 1) {
            return false;
        }

        return email.chars().noneMatch(character -> " \t\n\013\f\r".indexOf(character) >= 0);
    }

    private static Enrollment pending(HttpSession session) {
        Object value = session.getAttribute(SESSION_KEY);
        if (value instanceof Enrollment enrollment
                && Instant.now().isBefore(enrollment.expiresAt)) {
            return enrollment;
        }
        return null;
    }

    private static ResponseEntity<String> form(Enrollment enrollment, CsrfToken csrf,
            HttpStatus status, String feedback) {
        String secret = base32(enrollment.secret);
        String label = UriUtils.encodePathSegment(
            "SoukPlace:" + enrollment.email, StandardCharsets.UTF_8);
        String uri = "otpauth://totp/" + label + "?secret=" + secret
            + "&issuer=SoukPlace&algorithm=SHA1&digits=6&period=30";
        String image = Base64.getEncoder().encodeToString(TotpQrCode.png(uri));

        return page(status, """
            %s
            <p>Scannez ce QR code avec votre application d’authentification.</p>
            <img src="data:image/png;base64,%s" width="256" height="256"
                 alt="QR code de configuration SoukPlace">
            <details>
                <summary>Saisir la clé manuellement</summary>
                <p><code>%s</code></p>
            </details>
            <form method="post" action="/inscription/authentificateur">
                <input type="hidden" name="%s" value="%s">
                <label for="code">Code à six chiffres</label>
                <input id="code" name="code" type="text" inputmode="numeric"
                       autocomplete="one-time-code" pattern="[0-9]{6}" maxlength="6" required>
                <button class="button" type="submit">Activer mon compte</button>
            </form>
            """.formatted(feedback, image, secret, HtmlUtils.htmlEscape(csrf.getParameterName()),
                HtmlUtils.htmlEscape(csrf.getToken())));
    }

    private static boolean validCode(byte[] secret, String code, Instant now) {
        if (!CODE.matcher(code).matches()) {
            return false;
        }

        byte[] submitted = code.getBytes(StandardCharsets.US_ASCII);
        long step = now.getEpochSecond() / 30;
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            for (long candidate = step - 1; candidate <= step + 1; candidate++) {
                byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES)
                    .putLong(candidate).array());
                int offset = hash[hash.length - 1] & 15;
                int number = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt()
                    & Integer.MAX_VALUE;
                byte[] expected = String.format(Locale.ROOT, "%06d", number % 1_000_000)
                    .getBytes(StandardCharsets.US_ASCII);
                if (MessageDigest.isEqual(expected, submitted)) {
                    return true;
                }
            }
            return false;
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Vérification TOTP indisponible.", error);
        }
    }

    static String base32(byte[] secret) {
        StringBuilder encoded = new StringBuilder(secret.length * 8 / 5);
        int buffer = 0;
        int bits = 0;
        for (byte value : secret) {
            buffer = (buffer << 8) | (value & 255);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                encoded.append(BASE32.charAt((buffer >>> bits) & 31));
            }
        }
        return encoded.toString();
    }

    private static ResponseEntity<String> redirect(String location) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
            .location(URI.create(location))
            .cacheControl(CacheControl.noStore())
            .build();
    }

    static ResponseEntity<String> page(HttpStatus status, String content) {
        return ResponseEntity.status(status)
            .cacheControl(CacheControl.noStore())
            .header("Referrer-Policy", "no-referrer")
            .body("""
                <!doctype html>
                <html lang="fr">
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>Activation du compte | SoukPlace</title>
                    <link rel="stylesheet" href="/style.css">
                </head>
                <body>
                    <main class="enrollment">
                        <a class="brand" href="/">&#10035; SoukPlace</a>
                        <section class="enrollment-card" aria-labelledby="enrollment-title">
                            <header class="enrollment-header">
                                <h1 id="enrollment-title">Vérification en deux étapes</h1>
                            </header>
                            <div class="enrollment-content">%s</div>
                        </section>
                    </main>
                </body>
                </html>
                """.formatted(content));
    }

    private static final class Enrollment {
        private final String email;
        private final String passwordHash;
        private final byte[] secret;
        private final Instant expiresAt;
        private int attempts;

        Enrollment(String email, String passwordHash, byte[] secret, Instant expiresAt) {
            this.email = email;
            this.passwordHash = passwordHash;
            this.secret = secret;
            this.expiresAt = expiresAt;
        }
    }
}
