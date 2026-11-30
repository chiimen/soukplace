package tn.soukplace;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

@RestController
class PasswordResetController {
    private static final String HTML = "text/html;charset=UTF-8";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate database;
    private final PasswordEncoder passwords;
    private final JavaMailSender mail;
    private final String publicBaseUrl;
    private final String mailFrom;

    PasswordResetController(JdbcTemplate database, PasswordEncoder passwords,
            JavaMailSender mail,
            @Value("${SOUKPLACE_PUBLIC_BASE_URL}") String publicBaseUrl,
            @Value("${SOUKPLACE_MAIL_FROM:soukplace@example.test}") String mailFrom) {
        this.database = database;
        this.passwords = passwords;
        this.mail = mail;
        this.publicBaseUrl = publicBaseUrl;
        this.mailFrom = mailFrom;
    }

    @GetMapping(value = "/mot-de-passe-oublie", produces = HTML)
    ResponseEntity<String> requestForm(CsrfToken csrf) {
        return page(HttpStatus.OK, "Mot de passe oubli&eacute;", """
            <form class="reset-form" method="post" action="/mot-de-passe-oublie">
                %s
                <label for="email">Adresse e-mail</label>
                <input id="email" name="email" type="email"
                       autocomplete="email" maxlength="254" required>
                <button class="button" type="submit">Envoyer le lien</button>
            </form>
            """.formatted(csrfField(csrf)));
    }

    @PostMapping(value = "/mot-de-passe-oublie", produces = HTML)
    @Transactional
    public ResponseEntity<String> requestReset(@RequestParam("email") String email) {
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        var accounts = database.query("""
            SELECT id FROM user_account
            WHERE email = ? AND email_verified_at IS NOT NULL
              AND role = 'EXPOSANT'
            FOR UPDATE
            """, (row, index) -> row.getObject("id", UUID.class), normalized);

        if (!accounts.isEmpty()) {
            byte[] random = new byte[32];
            RANDOM.nextBytes(random);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(random);

            database.update("""
                INSERT INTO password_reset_token (token_hash, user_id, expires_at)
                VALUES (?, ?, now() + interval '30 minutes')
                """, hash(token), accounts.get(0));

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(mailFrom);
            message.setTo(normalized);
            message.setSubject("SoukPlace - Reinitialisation du mot de passe");
            message.setText("Pour changer votre mot de passe, ouvrez ce lien valable 30 minutes :\n\n"
                + publicBaseUrl + "/reinitialiser-mot-de-passe?token=" + token);
            mail.send(message);
        }

        return page(HttpStatus.OK, "V&eacute;rifiez votre bo&icirc;te e-mail", """
            <p>Si un compte actif correspond &agrave; cette adresse,
               vous recevrez un lien de r&eacute;initialisation.</p>
            """);
    }

    @GetMapping(value = "/reinitialiser-mot-de-passe", produces = HTML)
    ResponseEntity<String> resetForm(@RequestParam("token") String token, CsrfToken csrf) {
        if (!validToken(token)) {
            return invalidLink();
        }
        return passwordForm(token, csrf, HttpStatus.OK, "");
    }

    @PostMapping(value = "/reinitialiser-mot-de-passe", produces = HTML)
    @Transactional
    public ResponseEntity<String> reset(
            @RequestParam("token") String token,
            @RequestParam("password") String password,
            CsrfToken csrf) {
        if (!validToken(token)) {
            return invalidLink();
        }
        if (password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return passwordForm(token, csrf, HttpStatus.BAD_REQUEST, """
                <p role="alert">Choisissez au moins 12 caract&egrave;res
                   et au maximum 72 octets en UTF-8.</p>
                """);
        }

        byte[] tokenHash = hash(token);
        var accounts = database.query("""
            SELECT u.id FROM user_account u
            JOIN password_reset_token t ON t.user_id = u.id
            WHERE t.token_hash = ? AND u.email_verified_at IS NOT NULL
              AND u.role = 'EXPOSANT'
            FOR UPDATE OF u
            """, (row, index) -> row.getObject("id", UUID.class), tokenHash);

        if (accounts.isEmpty()) {
            return invalidLink();
        }

        UUID accountId = accounts.get(0);
        int consumed = database.update("""
            UPDATE password_reset_token
            SET used_at = clock_timestamp()
            WHERE token_hash = ? AND used_at IS NULL AND expires_at > clock_timestamp()
            """, tokenHash);

        if (consumed != 1) {
            return invalidLink();
        }

        database.update("""
            UPDATE user_account
            SET password_hash = ?, session_version = session_version + 1
            WHERE id = ?
            """, passwords.encode(password), accountId);

        database.update("""
            UPDATE password_reset_token SET used_at = clock_timestamp()
            WHERE user_id = ? AND used_at IS NULL
            """, accountId);

        return page(HttpStatus.OK, "Mot de passe modifi&eacute;", """
            <p>Connectez-vous avec votre nouveau mot de passe.</p>
            """);
    }

    private static ResponseEntity<String> passwordForm(
            String token, CsrfToken csrf, HttpStatus status, String feedback) {
        return page(status, "Nouveau mot de passe", """
            %s
            <form class="reset-form" method="post" action="/reinitialiser-mot-de-passe">
                %s
                <input type="hidden" name="token" value="%s">
                <label for="password">Nouveau mot de passe</label>
                <input id="password" name="password" type="password"
                       autocomplete="new-password" minlength="12" required>
                <button class="button" type="submit">Enregistrer</button>
            </form>
            """.formatted(feedback, csrfField(csrf), token));
    }

    private static String csrfField(CsrfToken csrf) {
        return """
            <input type="hidden" name="%s" value="%s">
            """.formatted(HtmlUtils.htmlEscape(csrf.getParameterName()),
                HtmlUtils.htmlEscape(csrf.getToken()));
    }

    private static boolean validToken(String token) {
        return token.matches("[A-Za-z0-9_-]{43}");
    }

    private static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 indisponible", error);
        }
    }

    private static ResponseEntity<String> invalidLink() {
        return page(HttpStatus.BAD_REQUEST, "Lien indisponible", """
            <p>Ce lien est invalide, expir&eacute; ou d&eacute;j&agrave; utilis&eacute;.</p>
            <p><a href="/mot-de-passe-oublie">Demander un nouveau lien</a></p>
            """);
    }

    private static ResponseEntity<String> page(HttpStatus status, String title, String content) {
        return ResponseEntity.status(status)
            .contentType(MediaType.parseMediaType(HTML))
            .header("Cache-Control", "no-store")
            .header("Referrer-Policy", "no-referrer")
            .body("""
                <!doctype html>
                <html lang="fr">
                <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>%s | SoukPlace</title>
                    <link rel="stylesheet" href="/style.css">
                    <style>
                        .reset-card { max-width: 460px; margin: 3rem auto;
                            padding: 1.5rem; border-radius: 1rem; background: #fffdf7; }
                        .reset-card h1 { font-size: clamp(2rem, 7vw, 3rem); }
                        .reset-form { display: grid; gap: .75rem; }
                        .reset-form input { font: inherit; padding: .65rem;
                            border: 1px solid #9a9d90; border-radius: .5rem; }
                        .reset-form button { border: 0; cursor: pointer; }
                    </style>
                </head>
                <body>
                    <header><nav><a class="brand" href="/">SoukPlace</a></nav></header>
                    <main>
                        <section class="reset-card">
                            <h1>%s</h1>
                            %s
                            <p><a href="/login">Retour &agrave; la connexion</a></p>
                        </section>
                    </main>
                </body>
                </html>
                """.formatted(title, title, content));
    }
}