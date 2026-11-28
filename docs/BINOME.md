# Collaboration GitHub

La personne qui crée le dépôt initialise le projet extrait, configure son identité et crée sur GitHub un dépôt privé vide nommé `soukplace`. Dans les commandes, remplacez les valeurs d’exemple par vos propres informations.

```powershell
git init -b main
git config user.name "Prénom Nom"
git config user.email "Votre adresse GitHub ou noreply"
git add .
git diff --cached --stat
git commit -m "Initialise le socle SoukPlace"
git remote add origin https://github.com/VOTRE-COMPTE/soukplace.git
git push -u origin main
git switch -c develop
git push -u origin develop
```

Dans **Settings → Collaborators**, invitez la collègue par son pseudo GitHub. Après acceptation, elle clone avec son propre compte.

```powershell
git clone https://github.com/VOTRE-COMPTE/soukplace.git
cd soukplace
git config user.name "Prénom Nom"
git config user.email "Votre adresse GitHub ou noreply"
git switch develop
```

## Pour chaque tâche

```powershell
git switch develop
git pull --ff-only
git switch -c feature/comptes
# Après modification et test
git add src
git diff --cached
git commit -m "Ajoute l’inscription exposant"
git push -u origin feature/comptes
```

Dans GitHub, ouvrez une PR vers `develop`, liez l’issue et demandez la relecture de votre collègue. Mettez `main` à jour par PR depuis `develop` après validation. Activez la protection de `main` si l’offre le permet.

En cas de conflit, sur votre branche lancez `git fetch origin` puis `git merge origin/develop`. Lisez les deux modifications et décidez ensemble si elles touchent le même comportement. Corrigez les fichiers, testez, puis faites `git add`, `git commit` et `git push`.

## Répartition proposée

| Tâche | Responsable | Relecture | Preuve attendue |
|---|---|---|---|
| Comptes, e-mails et MFA | Imen | Binôme | PR et démonstration navigateur |
| Candidatures, stands et attribution | Binôme | Imen | PR et tests PostgreSQL |
| Jenkins, SonarQube et Nexus | Imen | Binôme | Exécutions et artefacts |
| Minikube et supervision | Binôme | Imen | Smoke tests, rollback et alerte |

Chaque personne consigne ses contributions réelles dans les issues et les PR. Pour figer la démo depuis `main`, créez et poussez un tag annoté, par exemple `git tag -a v1.0.0 -m "Version de soutenance"` puis `git push origin v1.0.0`.
