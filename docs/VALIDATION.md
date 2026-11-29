# Validation SoukPlace

SoukPlace comprend un calendrier public, un plan de 12 stands, l’inscription des exposants avec activation par e-mail, la réinitialisation du mot de passe, l’authentification administrateur avec MFA TOTP et la gestion des candidatures. L’administration permet de modifier le calendrier, de proposer les stands compatibles, d’attribuer un stand et de le libérer. Les données du marché sont fictives et les e-mails de démonstration sont reçus dans Mailpit.

## Référence de la démo CI/CD

- Dépôt GitHub privé — `chiimen/soukplace`
- Branche testée — `feature/ci-jenkins`
- Commit — `21d3d759620b3b020516aca8ef32d7c35b4c9691`
- Déclenchement — `Started by GitHub push by chiimen`
- Résultat — 5 tests unitaires et 4 tests d’intégration réussis, Quality Gate `PASSED`, pipeline `Finished: SUCCESS`
- Image publiée — `imenchi/soukplace@sha256:4ab87b22908d89f9370bc583b1458fccae148f53a07ccf4852cd674a02a2a22f`

Cette référence identifie l’image publiée par le build automatique. La preuve Minikube indiquera le digest effectivement déployé et testé.

## Matrice des exigences

| Exigence | Fichier ou configuration | Vérification et preuve | État |
|---|---|---|---|
| E01 | Dépôt GitHub privé et branches par fonctionnalité | Historique des commits, branches CI et release. Confirmer les PR, les revues et le tag de soutenance. | Partiellement validé |
| E02 | `Jenkinsfile`, job `SoukPlace-CI` et webhook GitHub relayé par Smee | Le push sur `feature/ci-jenkins` a déclenché automatiquement le build du commit `21d3d75`. La console indique `Started by GitHub push by chiimen`. Aucun déclenchement par PR n’est démontré. | Push validé |
| E03 | `pom.xml`, Maven et étapes Jenkins | Build non interactif réussi. JAR versionné archivé avec empreinte et associé au commit du build. | Validé |
| E04 | Surefire, `MarketControllerTest` et `AdminCalendarControllerTest` | 5 tests unitaires réussis sur 2 composants, dont 2 cas d’erreur de calendrier. Le build de démonstration #3 échoue sur un test volontaire et saute l’archivage du JAR. | Validé |
| E05 | Failsafe, Testcontainers et PostgreSQL | 4 tests d’intégration réussis. Rapport Failsafe distinct : lecture des stands, persistance d’une candidature, refus d’une seconde attribution successive et vérification TOTP. | Validé |
| E06 | JaCoCo, SonarQube et Quality Gate dans Jenkins | Rapport XML importé. Le gate a bloqué la livraison à 0 % de couverture du nouveau code pour un seuil de 80 %, puis est repassé à `PASSED` après l’ajout du test MFA. L’objectif proposé de 60 % sur la logique métier reste à évaluer séparément. | Gate bloquant validé |
| E07 | Nexus, `maven-snapshots` et `maven-releases` | JAR et POM visibles pour `tn.soukplace:soukplace:0.1.0-SNAPSHOT` et `tn.soukplace:soukplace:0.1.0`. Publication snapshot réussie dans Jenkins. Le `409` prouve le refus d’écraser la release. Retrouver le premier build release réussi pour établir sa traçabilité complète. | Artefacts vérifiés |
| E08 | `Dockerfile`, `compose.yaml` et Docker Hub | Démarrage local confirmé avec `UP` et 12 stands. Image versionnée poussée par Jenkins avec commit, tag et digest dans `target/image-reference.txt`. | Validé |
| E09 | Minikube et manifests Kubernetes | Joindre les preuves de santé, du test métier, de la persistance PostgreSQL et du rollback. Noter le digest réellement déployé. | Preuves à intégrer |
| E10 | Prometheus et Grafana | Joindre le dashboard exporté et la preuve du déclenchement puis de la résolution d’une alerte. | Preuves à intégrer |
| E11 | OWASP Dependency-Check et Trivy | Joindre les rapports, les seuils retenus et une preuve de blocage dans le pipeline. | Preuves à intégrer |
| E12 | `README.md` et procédures d’exploitation | Démarrage local documenté. Prouver un démarrage depuis un clone neuf et une restauration PostgreSQL, puis compléter les procédures de reprise. | Partiellement validé |

## Vérifications restantes avant la soutenance

1. Vérifier en navigateur le refus d’accès à `/admin` avant le code TOTP, puis l’accès après un code valide. Vérifier aussi le lien de réinitialisation à usage unique et l’invalidation d’une ancienne session.
2. Occuper A2, puis déposer la candidature de Leïla pour 4 m² avec prise. Vérifier que seul B1 ressort, l’attribuer, confirmer son affichage côté exposant et le libérer.
3. Tester deux attributions simultanées du même stand. Le test PostgreSQL actuel couvre déjà une deuxième attribution successive.
4. Ajouter les résultats de Minikube, de la supervision et des scans qui ont effectivement été exécutés. Associer chaque preuve au build, au commit ou au digest correspondant.