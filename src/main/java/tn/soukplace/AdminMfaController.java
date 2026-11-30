package tn.soukplace;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

@RestController
class AdminMfaController {
    private static final String HTML = "text/html;charset=UTF-8";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private final JdbcTemplate database;
    private final TransactionTemplate transactions;
    private final byte[] encryptionKey;
    private final String bootstrapEmail;
    private final byte[] bootstrapSecret;

    AdminMfaController(JdbcTemplate database, TransactionTemplate transactions,
            @Value("${SOUKPLACE_MFA_KEY:}") String configuredKey,
            @Value("${SOUKPLACE_MFA_BOOTSTRAP_EMAIL:}") String bootstrapEmail,
            @Value("${SOUKPLACE_MFA_BOOTSTRAP_SECRET:}") String configuredSecret) {
        this.database = database;
        this.transactions = transactions;
        this.encryptionKey = configuredKey.isBlank()
            ? new byte[0] : Base64.getDecoder().decode(configuredKey);
        this.bootstrapEmail = bootstrapEmail.strip().toLowerCase(Locale.ROOT);
        this.bootstrapSecret = configuredSecret.isBlank()
            ? new byte[0] : decodeBase32(configuredSecret);

        if (!configuredKey.isBlank() && encryptionKey.length != 32) {
            throw new IllegalArgumentException("SOUKPLACE_MFA_KEY must decode to 32 bytes");
        }
        if (!configuredSecret.isBlank() && bootstrapSecret.length != 20) {
            throw new IllegalArgumentException("MFA bootstrap secret must decode to 20 bytes");
        }
    }

    @GetMapping(value = "/admin/mfa", produces = HTML)
    ResponseEntity<String> challenge(CsrfToken csrf) {
        return form(HttpStatus.OK, csrf, "");
    }

    @PostMapping(value = "/admin/mfa", produces = HTML)
    ResponseEntity<String> verify(@RequestParam("code") String code, CsrfToken csrf,
            Authentication authentication, HttpServletRequest request,
            HttpServletResponse response) {
        Outcome outcome = transactions.execute(
            status -> verifyInDatabase(authentication.getName(), code));

        if (outcome == Outcome.LOCKED) {
            return form(HttpStatus.TOO_MANY_REQUESTS, csrf,
                "Trop de tentatives. R&eacute;essayez dans quelques minutes.");
        }
        if (outcome == Outcome.UNAVAILABLE) {
            return form(HttpStatus.SERVICE_UNAVAILABLE, csrf,
                "La configuration MFA de ce compte est indisponible.");
        }
        if (outcome != Outcome.ACCEPTED) {
            return form(HttpStatus.BAD_REQUEST, csrf,
                "Code incorrect, expir&eacute; ou d&eacute;j&agrave; utilis&eacute;.");
        }

        var elevated = UsernamePasswordAuthenticationToken.authenticated(
            authentication.getPrincipal(), null,
            List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(elevated);

        request.changeSessionId();
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);

        return ResponseEntity.status(HttpStatus.SEE_OTHER)
            .header("Location", request.getContextPath() + "/admin")
            .header("Cache-Control", "no-store")
            .build();
    }

    @GetMapping(value = "/admin", produces = HTML)
    ResponseEntity<String> admin(CsrfToken csrf) {
        return page(HttpStatus.OK, "Tableau de bord", """
            <div class="admin-dashboard">
                <p>Gérez les demandes de stand et les dates du marché.</p>

                <div class="admin-dashboard-grid">
                    <article class="admin-dashboard-card">
                        <h2>Candidatures</h2>
                        <p>Consultez les demandes des exposants, attribuez les stands
                           et suivez les décisions.</p>
                        <a class="button" href="/admin/candidatures">Gérer les candidatures</a>
                    </article>

                    <article class="admin-dashboard-card">
                        <h2>Calendrier</h2>
                        <p>Modifiez les dates du marché et la date limite de candidature.</p>
                        <a class="button" href="/admin/calendrier">Modifier le calendrier</a>
                    </article>
                </div>

                <div class="admin-dashboard-actions">
                    <a href="/#plan">Voir le plan public</a>
                    <form method="post" action="/logout">
                        %s
                        <button class="button" type="submit">Se déconnecter</button>
                    </form>
                </div>
            </div>
            """.formatted(csrfField(csrf)));
    }

    private Outcome verifyInDatabase(String email, String code) {
        if (encryptionKey.length == 0) {
            return Outcome.UNAVAILABLE;
        }

        var accounts = database.query("""
            SELECT id FROM user_account
            WHERE email = ? AND role = 'ADMIN' AND email_verified_at IS NOT NULL
            FOR UPDATE
            """, (row, index) -> row.getObject("id", UUID.class), email);

        if (accounts.isEmpty()) {
            return Outcome.UNAVAILABLE;
        }
        UUID accountId = accounts.get(0);

        var settings = database.query("""
            SELECT encrypted_secret, last_used_step, failed_attempts, locked_until,
                   locked_until > clock_timestamp() AS locked
            FROM admin_totp WHERE user_id = ? FOR UPDATE
            """, (row, index) -> new TotpSettings(
                row.getBytes("encrypted_secret"),
                row.getObject("last_used_step", Long.class),
                row.getInt("failed_attempts"),
                row.getTimestamp("locked_until") != null,
                row.getBoolean("locked")), accountId);

        TotpSettings config;
        if (settings.isEmpty()) {
            if (!email.equals(bootstrapEmail) || bootstrapSecret.length == 0) {
                return Outcome.UNAVAILABLE;
            }
            byte[] encrypted = encrypt(bootstrapSecret);
            database.update("""
                INSERT INTO admin_totp (user_id, encrypted_secret) VALUES (?, ?)
                """, accountId, encrypted);
            config = new TotpSettings(encrypted, null, 0, false, false);
        } else {
            config = settings.get(0);
        }

        if (config.locked()) {
            return Outcome.LOCKED;
        }

        long step = Instant.now().getEpochSecond() / 30;
        long matchedStep = matchingStep(decrypt(config.secret()), code, step, config.lastStep());
        if (matchedStep < 0) {
            int failures = config.hadLock() ? 1 : config.failures() + 1;
            database.update("""
                UPDATE admin_totp
                SET failed_attempts = ?,
                    locked_until = CASE WHEN ? >= 5
                        THEN clock_timestamp() + interval '5 minutes' ELSE NULL END
                WHERE user_id = ?
                """, failures, failures, accountId);
            return failures >= 5 ? Outcome.LOCKED : Outcome.INVALID;
        }

        database.update("""
            UPDATE admin_totp
            SET verified_at = coalesce(verified_at, clock_timestamp()),
                last_used_step = ?, failed_attempts = 0, locked_until = NULL
            WHERE user_id = ?
            """, matchedStep, accountId);
        return Outcome.ACCEPTED;
    }

    static long matchingStep(byte[] secret, String code, long step, Long lastStep) {
        if (!code.matches("[0-9]{6}")) {
            return -1;
        }
        byte[] submitted = code.getBytes(StandardCharsets.US_ASCII);
        for (long candidate = step - 1; candidate <= step + 1; candidate++) {
            if ((lastStep == null || candidate > lastStep)
                    && MessageDigest.isEqual(submitted, totp(secret, candidate))) {
                return candidate;
            }
        }
        return -1;
    }

    private static byte[] totp(byte[] secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 0x0f;
            int number = (ByteBuffer.wrap(hash, offset, 4).getInt() & 0x7fffffff) % 1_000_000;
            return String.format(Locale.ROOT, "%06d", number)
                .getBytes(StandardCharsets.US_ASCII);
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("TOTP indisponible", error);
        }
    }

    boolean mfaConfigured() {
        return encryptionKey.length == 32;
    }

    byte[] encrypt(byte[] secret) {
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        byte[] encrypted = crypt(Cipher.ENCRYPT_MODE, nonce, secret);
        return ByteBuffer.allocate(nonce.length + encrypted.length)
            .put(nonce).put(encrypted).array();
    }

    byte[] decrypt(byte[] stored) {
        return crypt(Cipher.DECRYPT_MODE, Arrays.copyOfRange(stored, 0, 12),
            Arrays.copyOfRange(stored, 12, stored.length));
    }

    private byte[] crypt(int mode, byte[] nonce, byte[] input) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(encryptionKey, "AES"),
                new GCMParameterSpec(128, nonce));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Secret MFA indisponible", error);
        }
    }

    private static byte[] decodeBase32(String secret) {
        if (!secret.matches("[A-Z2-7]{32}")) {
            throw new IllegalArgumentException("MFA bootstrap secret must be 32 Base32 characters");
        }
        var output = new ByteArrayOutputStream();
        int buffer = 0;
        int bits = 0;
        for (char character : secret.toCharArray()) {
            buffer = (buffer << 5) | BASE32.indexOf(character);
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                output.write((buffer >>> bits) & 0xff);
            }
        }
        return output.toByteArray();
    }

    private static ResponseEntity<String> form(HttpStatus status, CsrfToken csrf, String message) {
        String feedback = message.isEmpty() ? "" : "<p role=\"alert\">" + message + "</p>";
        return page(status, "V&eacute;rification en deux &eacute;tapes", """
            %s
            <p>Saisissez le code &agrave; six chiffres de votre application d&rsquo;authentification.</p>
            <form method="post" action="/admin/mfa">
                %s
                <label for="code">Code de s&eacute;curit&eacute;</label>
                <input id="code" name="code" type="text" inputmode="numeric"
                       autocomplete="one-time-code" pattern="[0-9]{6}" maxlength="6" required>
                <button class="button" type="submit">V&eacute;rifier</button>
            </form>
            """.formatted(feedback, csrfField(csrf)));
    }

    private static String csrfField(CsrfToken csrf) {
        return "<input type=\"hidden\" name=\"%s\" value=\"%s\">".formatted(
            HtmlUtils.htmlEscape(csrf.getParameterName()),
            HtmlUtils.htmlEscape(csrf.getToken()));
    }

    private static ResponseEntity<String> page(HttpStatus status, String title, String content) {
        return ResponseEntity.status(status)
            .header("Cache-Control", "no-store")
            .body("""
                <!doctype html>
                <html lang="fr">
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>%s | SoukPlace</title>
                    <link rel="stylesheet" href="/style.css">
                    <style>
                        .mfa-card { max-width: 480px; margin: 3rem auto; padding: 2rem;
                            background: #fffdf7; border: 1px solid #ddd6c8; border-radius: 1rem; }
                        .mfa-card h1 { font-size: clamp(2rem, 7vw, 3rem); }
                        .mfa-card form { display: grid; gap: .65rem; }
                        .mfa-card input[type="text"] { padding: .7rem; font: inherit;
                            border: 1px solid #9a9d90; border-radius: .5rem; }
                        .mfa-card button { border: 0; cursor: pointer; }
                        .mfa-card [role="alert"] { color: #743520; }
                    </style>
                </head>
                <body>
                    <header><nav><a class="brand" href="/">SoukPlace</a></nav></header>
                    <main>
                        <section class="mfa-card">
                            <h1>%s</h1>
                            %s
                        </section>
                    </main>
                </body>
                </html>
                """.formatted(title, title, content));
    }

    private enum Outcome { ACCEPTED, INVALID, LOCKED, UNAVAILABLE }

    private static final class TotpSettings {
        private final byte[] secret;
        private final Long lastStep;
        private final int failures;
        private final boolean hadLock;
        private final boolean locked;

        private TotpSettings(byte[] secret, Long lastStep, int failures,
                boolean hadLock, boolean locked) {
            this.secret = secret.clone();
            this.lastStep = lastStep;
            this.failures = failures;
            this.hadLock = hadLock;
            this.locked = locked;
        }

        private byte[] secret() {
            return secret.clone();
        }

        private Long lastStep() {
            return lastStep;
        }

        private int failures() {
            return failures;
        }

        private boolean hadLock() {
            return hadLock;
        }

        private boolean locked() {
            return locked;
        }
    }
}
