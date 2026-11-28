package tn.soukplace;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ExhibitorController {
    @GetMapping(value = "/exposant", produces = MediaType.TEXT_HTML_VALUE)
    String exhibitorPage() {
        return """
            <!doctype html>
            <html lang="fr">
            <head>
                <meta charset="utf-8">
                <title>Espace exposant | SoukPlace</title>
                <link rel="stylesheet" href="/style.css">
            </head>
            <body>
                <main>
                    <h1>Espace exposant</h1>
                    <p>Votre compte est actif et vous etes connecte.</p>
                    <p><a href="/logout">Se deconnecter</a></p>
                </main>
            </body>
            </html>
            """;
    }
}
