package tn.soukplace;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class RegistrationController {
    private static final Pattern EMAIL =
        Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate database;
    private final JavaMailSender mail;
    private final String publicBaseUrl;
    private final String mailFrom;
    private final PasswordEncoder passwords;

    RegistrationController(
            JdbcTemplate database,
            JavaMailSender mail,
            @Value("${SOUKPLACE_PUBLIC_BASE_URL}") String publicBaseUrl,
            @Value("${SOUKPLACE_MAIL_FROM:soukplace@example.test}") String mailFrom,
            PasswordEncoder passwords) {
        this.database = database;
        this.mail = mail;
        this.publicBaseUrl = publicBaseUrl;
        this.mailFrom = mailFrom;
        this.passwords = passwords;
    }

    @GetMapping("/api/auth/register/csrf")
    ResponseEntity<RegistrationCsrf> registrationCsrf(CsrfToken csrf) {
        return ResponseEntity.ok()
            .header("Cache-Control", "no-store")
            .body(new RegistrationCsrf(csrf.getHeaderName(), csrf.getToken()));
    }

    @PostMapping("/api/auth/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Transactional
    public RegistrationResponse register(@RequestBody RegistrationRequest request) {
        String email = request.email() == null
            ? ""
            : request.email().strip().toLowerCase(Locale.ROOT);

        if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Adresse e-mail invalide.");
        }

        String password = request.password();
        if (password == null || password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Mot de passe invalide.");
        }

        UUID accountId = UUID.randomUUID();
        int inserted = database.update("""
            INSERT INTO user_account (id, email, password_hash)
            VALUES (?, ?, ?)
            ON CONFLICT (email) DO NOTHING
            """, accountId, email, passwords.encode(password));

        if (inserted == 1) {
            String token = newToken();
            database.update("""
                INSERT INTO email_activation_token (token_hash, user_id, expires_at)
                VALUES (?, ?, now() + interval '30 minutes')
                """, hash(token), accountId);

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(mailFrom);
            message.setTo(email);
            message.setSubject("SoukPlace - Activation du compte");
            message.setText(
                "Pour activer votre compte, ouvrez ce lien (valable 30 minutes) :\n\n"
                    + publicBaseUrl + "/activation?token=" + token);
            mail.send(message);
        }

        return new RegistrationResponse("Demande d'inscription recue.");
    }

    @GetMapping(value = "/activation", produces = MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> activationPage(
            @RequestParam("token") String token, CsrfToken csrf) {
        validateToken(token);

        String page = """
            <!doctype html>
            <html lang="fr">
            <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Activer mon compte | SoukPlace</title>
            </head>
            <body>
                <h1>Activer mon compte SoukPlace</h1>
                <form method="post" action="/activation">
                    <input type="hidden" name="token" value="%s">
                    <input type="hidden" name="%s" value="%s">
                    <button type="submit">Activer mon compte</button>
                </form>
            </body>
            </html>
            """.formatted(token, csrf.getParameterName(), csrf.getToken());

        return ResponseEntity.ok()
            .header("Cache-Control", "no-store")
            .header("Referrer-Policy", "no-referrer")
            .body(page);
    }

    @PostMapping(value = "/activation", produces = MediaType.TEXT_PLAIN_VALUE)
    @Transactional
    public ResponseEntity<String> activate(@RequestParam("token") String token) {
        validateToken(token);

        int activated = database.update("""
            WITH consumed AS (
                UPDATE email_activation_token
                SET used_at = now()
                WHERE token_hash = ?
                  AND used_at IS NULL
                  AND expires_at > now()
                RETURNING user_id
            )
            UPDATE user_account
            SET email_verified_at = now()
            WHERE id IN (SELECT user_id FROM consumed)
              AND email_verified_at IS NULL
            """, hash(token));

        if (activated != 1) {
            return ResponseEntity.badRequest().body("Lien invalide, expire ou deja utilise.");
        }

        return ResponseEntity.ok("Compte active.");
    }

    private static void validateToken(String token) {
        if (!TOKEN.matcher(token).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lien invalide.");
        }
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 indisponible", error);
        }
    }

    record RegistrationRequest(String email, String password) {}
    record RegistrationResponse(String message) {}
    record RegistrationCsrf(String headerName, String token) {}
}