package tn.soukplace;

import java.security.Principal;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

@RestController
class ExhibitorController {
    @GetMapping(value = "/exposant", produces = "text/html;charset=UTF-8")
    String exhibitorPage(Principal principal, CsrfToken csrf) {
        return """
            <!doctype html>
            <html lang="fr">
            <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Espace exposant | SoukPlace</title>
                <link rel="stylesheet" href="/style.css">
                <style>
                    .account-nav-actions {
                        display: flex;
                        flex-wrap: wrap;
                        align-items: center;
                        gap: .75rem 1.25rem;
                    }
                    .account-nav-actions form { margin: 0; }
                    .account-logout {
                        padding: .45rem .75rem;
                        border: 1px solid #9a9d90;
                        border-radius: .5rem;
                        background: transparent;
                        color: inherit;
                        font: inherit;
                        cursor: pointer;
                    }
                    .account-title { font-size: clamp(2.5rem, 7vw, 4.5rem); }
                    .account-email { overflow-wrap: anywhere; }
                    .dashboard-card {
                        padding: 1.5rem;
                        border: 1px solid #ddd6c8;
                        border-radius: 1rem;
                        background: #fffdf7;
                    }
                    .dashboard-card h2 {
                        margin-top: 0;
                        font-size: clamp(1.8rem, 5vw, 2.5rem);
                    }
                    .dashboard-card p { margin-bottom: 0; }
                </style>
            </head>
            <body>
                <header>
                    <nav aria-label="Navigation principale">
                        <a class="brand" href="/">
                            <span aria-hidden="true">&#10035;</span> SoukPlace
                        </a>
                        <div class="account-nav-actions">
                            <a href="/#plan">Plan du march&eacute;</a>
                            <form method="post" action="/logout">
                                <input type="hidden" name="%s" value="%s">
                                <button class="account-logout" type="submit">
                                    Se d&eacute;connecter
                                </button>
                            </form>
                        </div>
                    </nav>
                </header>

                <main>
                    <section class="hero" aria-labelledby="account-title">
                        <div>
                            <p class="eyebrow">March&eacute; artisanal</p>
                            <h1 id="account-title" class="account-title">
                                Espace exposant
                            </h1>
                            <a class="button" href="/#plan">
                                Voir le plan du march&eacute;
                                <span aria-hidden="true">&#8599;</span>
                            </a>
                        </div>
                        <aside aria-label="Mon compte">
                            <dl>
                                <dt>Adresse e-mail</dt>
                                <dd class="account-email">%s</dd>
                                <dt>Statut du compte</dt>
                                <dd>Activ&eacute;</dd>
                            </dl>
                        </aside>
                    </section>

                    <section class="dashboard-card" aria-labelledby="applications-title">
                        <h2 id="applications-title">Mes candidatures</h2>
                        <p>Le d&eacute;p&ocirc;t de candidatures sera disponible
                           ici prochainement.</p>
                    </section>
                </main>

                <footer>SoukPlace &middot; March&eacute; artisanal</footer>
            </body>
            </html>
            """.formatted(
                HtmlUtils.htmlEscape(csrf.getParameterName()),
                HtmlUtils.htmlEscape(csrf.getToken()),
                HtmlUtils.htmlEscape(principal.getName()));
    }
}
