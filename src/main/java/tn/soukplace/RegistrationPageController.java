package tn.soukplace;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

@Controller
class RegistrationPageController {
    private static final String HTML = "text/html;charset=UTF-8";
    private final RegistrationController registration;

    RegistrationPageController(RegistrationController registration) {
        this.registration = registration;
    }

    @GetMapping(value = "/inscription", produces = HTML)
    ResponseEntity<String> form(CsrfToken csrf) {
        return ResponseEntity.ok().body(page(formContent(csrf, "")));
    }

    @PostMapping(value = "/inscription", produces = HTML)
    ResponseEntity<String> submit(
            @RequestParam("email") String email,
            @RequestParam("password") String password,
            CsrfToken csrf) {
        try {
            registration.register(
                new RegistrationController.RegistrationRequest(email, password));
        } catch (ResponseStatusException error) {
            if (error.getStatusCode().value() != 400) {
                throw error;
            }
            return ResponseEntity.badRequest().body(page(formContent(csrf, """
                <p role="alert">V&eacute;rifiez votre adresse e-mail et choisissez
                un mot de passe d&rsquo;au moins 12 caract&egrave;res.
                Pour ce test, utilisez entre 12 et 72 caract&egrave;res ASCII.</p>
                """)));
        }

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(page("""
            <h2>V&eacute;rifiez votre bo&icirc;te e-mail</h2>
            <p>Si cette adresse peut &ecirc;tre inscrite, vous recevrez
               un lien d&rsquo;activation valable 30 minutes.</p>
            <a class="button" href="/login">Aller &agrave; la connexion</a>
            """));
    }

    private static String formContent(CsrfToken csrf, String feedback) {
        return """
            %s
            <form class="signup-form" method="post" action="/inscription">
                <input type="hidden" name="%s" value="%s">

                <label for="email">Adresse e-mail</label>
                <input id="email" name="email" type="email"
                       autocomplete="email" maxlength="254" required>

                <label for="password">Mot de passe</label>
                <small id="password-help">Au moins 12 caract&egrave;res.</small>
                <input id="password" name="password" type="password"
                       autocomplete="new-password" minlength="12"
                       aria-describedby="password-help" required>

                <button class="button" type="submit">Cr&eacute;er mon compte</button>
            </form>
            <p>D&eacute;j&agrave; un compte ? <a href="/login">Se connecter</a></p>
            """.formatted(feedback, HtmlUtils.htmlEscape(csrf.getParameterName()),
                HtmlUtils.htmlEscape(csrf.getToken()));
    }

    private static String page(String content) {
        return """
            <!doctype html>
            <html lang="fr">
            <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Inscription | SoukPlace</title>
                <link rel="stylesheet" href="/style.css">
                <style>
                    .signup-card {
                        max-width: 460px;
                        margin: 3rem auto;
                        border: 1px solid #ddd6c8;
                        border-radius: 1rem;
                        overflow: hidden;
                        background: #fffdf7;
                    }
                    .signup-heading { background: #263e32; color: #f9f6ee; }
                    .signup-heading, .signup-content { padding: 1.5rem 2rem; }
                    .signup-heading h1, .signup-content h2 { font-size: 2rem; }
                    .signup-form { display: grid; gap: .65rem; }
                    .signup-form label { font-weight: 700; }
                    .signup-form input:not([type="hidden"]) {
                        min-width: 0;
                        padding: .7rem .8rem;
                        border: 1px solid #9a9d90;
                        border-radius: .5rem;
                        font: inherit;
                    }
                    .signup-form button {
                        justify-content: center;
                        border: 0;
                        cursor: pointer;
                    }
                    .signup-content [role="alert"] {
                        background: #f9e5dc;
                        color: #743520;
                        padding: .75rem;
                        border-radius: .5rem;
                    }
                </style>
            </head>
            <body>
                <header>
                    <nav aria-label="Navigation principale">
                        <a class="brand" href="/">SoukPlace</a>
                        <a href="/login">Se connecter</a>
                    </nav>
                </header>
                <main>
                    <section class="signup-card" aria-labelledby="signup-title">
                        <div class="signup-heading">
                            <p class="eyebrow">Espace exposant</p>
                            <h1 id="signup-title">Cr&eacute;er un compte</h1>
                        </div>
                        <div class="signup-content">%s</div>
                    </section>
                </main>
            </body>
            </html>
            """.formatted(content);
    }
}
