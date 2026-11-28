# Validation SoukPlace

Le socle comprend le calendrier, la migration PostgreSQL et le plan filtrable. L’inscription, le MFA, les candidatures et l’attribution restent à implémenter. Les stands du socle affichent uniquement leurs caractéristiques. Les valeurs du marché de mai 2027 sont fictives.

| Exigence | Fichier ou configuration | Vérification et preuve | État |
|---|---|---|---|
| E01 | GitHub et guide du binôme | PR de chacune, revues, historique et tag | À configurer |
| E02 | Jenkinsfile et webhook | Push et PR déclenchent des builds, URLs et traces de livraison | À réaliser |
| E03 | pom.xml et Dockerfile | Build non interactif, JAR et log associés au commit | Configuré, à exécuter |
| E04 | Surefire et JUnit | ≥ 5 scénarios sur ≥ 2 composants, ≥ 1 erreur, rapport et blocage contrôlé | 3 cas écrits, à compléter |
| E05 | Failsafe et PostgreSQL de test | ≥ 3 scénarios, ≥ 1 échec contrôlé, rapport distinct | À réaliser |
| E06 | SonarQube et JaCoCo | Gate bloquant, rapports avant/après, objectif proposé de couverture métier ≥ 60 % | À réaliser |
| E07 | Nexus | Publication snapshot et release, coordonnées et logs | À réaliser |
| E08 | Dockerfile, Compose et registre | Démarrage local et correspondance commit/version/digest | Compose prêt, à exécuter |
| E09 | Minikube | Persistance, sondes, santé et parcours métier, preuve de rollback | À réaliser |
| E10 | Prometheus et Grafana | Dashboard exporté, alerte déclenchée puis résolue | À réaliser |
| E11 | Dependency-Check et Trivy | Rapports et blocage contrôlé, seuils et secrets documentés | À réaliser |
| E12 | README et procédures d’exploitation | Démarrage depuis un clone, restauration et retour arrière | Guide local prêt, à compléter |

## Ordre de validation

1. Démarrer sur les deux PC. Vérifier la santé, les dates, les 12 stands et le filtre.
2. Tester l’activation unique par e-mail et la réinitialisation avec invalidation des sessions. En navigateur, vérifier le blocage admin après le mot de passe et l’accès admin après validation du TOTP. Vérifier que le formulaire MFA transmet le jeton CSRF de sa session.
3. Préparer A2 occupé. Avec la demande de Leïla (4 m² et prise), vérifier que seul B1 ressort, puis attribuer, consulter et libérer B1. Vérifier les contraintes d’unicité sur deux connexions PostgreSQL qui attribuent simultanément le même stand.
4. Passer aux jalons Jenkins, qualité et artefacts, déploiement et supervision. Archiver les rapports séparés et relier chaque preuve au commit ou au tag.
