package tn.soukplace;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.util.HtmlUtils;

@Controller
class LoginPageController {
    @GetMapping(value = "/login", produces = "text/html;charset=UTF-8")
    @ResponseBody
    String loginPage(
            @RequestParam(name = "error", required = false) String error,
            CsrfToken csrf) {
        String errorMessage = error == null ? "" : """
            <p class="login-error" role="alert">
                Connexion impossible. V&eacute;rifiez vos identifiants
                et assurez-vous d&rsquo;avoir activ&eacute; votre compte.
            </p>
            """;

        return """
            <!doctype html>
            <html lang="fr">
            <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Connexion | SoukPlace</title>
                <link rel="stylesheet" href="/style.css">
                <style>
                    .login-shell {
                        max-width: 460px;
                        margin: 3rem auto;
                        background: #fffdf7;
                        border: 1px solid #ddd6c8;
                        border-radius: 1rem;
                        overflow: hidden;
                    }
                    .login-heading {
                        background: #263e32;
                        color: #f9f6ee;
                        padding: 1.5rem 2rem;
                    }
                    .login-heading h1 {
                        font-size: clamp(2rem, 7vw, 3rem);
                    }
                    .login-form {
                        display: grid;
                        gap: .75rem;
                        padding: 1.5rem 2rem;
                    }
                    .login-form label {
                        font-weight: 700;
                    }
                    .login-form input {
                        width: 100%%;
                        font: inherit;
                        padding: .7rem .8rem;
                        border: 1px solid #9a9d90;
                        border-radius: .5rem;
                    }
                    .login-form button {
                        justify-content: center;
                        border: 0;
                        cursor: pointer;
                        font: inherit;
                        font-weight: 700;
                    }
                    .login-error {
                        background: #f9e5dc;
                        color: #743520;
                        padding: .75rem;
                        border-radius: .5rem;
                        margin: 0;
                    }
                    .login-links {
                        display: grid;
                        gap: .6rem;
                        padding: 0 2rem 1.5rem;
                    }
                    .login-links a {
                        justify-self: start;
                        font-weight: 700;
                    }
                </style>
            </head>
            <body>
                <header>
                    <nav aria-label="Navigation principale">
                        <a class="brand" href="/">SoukPlace</a>
                        <a href="/#plan">Plan du march&eacute;</a>
                    </nav>
                </header>
                <main>
                    <section class="login-shell" aria-labelledby="login-title">
                        <div class="login-heading">
                            <p class="eyebrow">Espace exposant</p>
                            <h1 id="login-title">Connexion</h1>
                        </div>

                        <form class="login-form" method="post" action="/login">
                            %s
                            <input type="hidden" name="%s" value="%s">

                            <label for="username">Adresse e-mail</label>
                            <input id="username" name="username" type="email"
                                   autocomplete="username" required>

                            <label for="password">Mot de passe</label>
                            <input id="password" name="password" type="password"
                                   autocomplete="current-password" required>

                            <button class="button" type="submit">Se connecter</button>
                        </form>

                        <div class="login-links">
                            <a href="/mot-de-passe-oublie">Mot de passe oubli&eacute; ?</a>
                            <a href="/inscription">Cr&eacute;er un compte exposant</a>
                        </div>
                    </section>
                </main>
            </body>
            </html>
            """.formatted(
                errorMessage,
                HtmlUtils.htmlEscape(csrf.getParameterName()),
                HtmlUtils.htmlEscape(csrf.getToken()));
    }
}