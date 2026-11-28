# SoukPlace

Socle de départ pour une plateforme d’attribution de stands de marché artisanal. L’interface publique affiche le calendrier et les douze stands issus de PostgreSQL. Les filtres mettent en évidence les stands selon leur surface et leur équipement électrique.

## Démarrage sous Windows

Prérequis · Git et Docker Desktop en mode conteneurs Linux. Toutes les commandes ci-dessous se lancent dans PowerShell à la racine du projet.

```powershell
Copy-Item .env.example .env
notepad .env
docker compose up --build -d
docker compose ps
Invoke-RestMethod http://127.0.0.1:8090/actuator/health
(Invoke-RestMethod http://127.0.0.1:8090/api/stands).Count
```

Remplacez la valeur d’exemple dans `.env` avant le démarrage. Attendez un statut `UP` et 12 stands. Ouvrez [SoukPlace](http://127.0.0.1:8090/) et [Mailpit](http://127.0.0.1:8026/). Mailpit attend l’intégration des e-mails applicatifs.

```powershell
docker compose logs --tail=80 app db
docker compose down
```

Compose utilise le projet `soukplace-restart` et un volume PostgreSQL dédié. Si une ancienne instance occupe les ports 8090 ou 8026, utilisez d’autres ports hôtes dans `compose.yaml`.

## Organisation

| Chemin | Rôle |
|---|---|
| `src/main/java` | Point de démarrage Spring Boot et API publique |
| `src/main/resources/static` | Interface responsive en français |
| `src/main/resources/db/migration` | Schéma et données fictives Flyway |
| `src/test/java` | Tests de la règle de date limite inclusive |
| `docs/BINOME.md` | GitHub, branches, PR et répartition |
| `docs/VALIDATION.md` | Jalons, scénarios et preuves |

Avec Java 17 et Maven installés, lancez `mvn -B -ntp verify`. Le build Docker lance aussi cette commande.

## Périmètre académique

Le cahier des charges exige la reprise d’un projet intégré de 4ᵉ année. SoukPlace est une nouvelle application. La décision de l’enseignant doit être consignée dans le rapport.
