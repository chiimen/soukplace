# Runbook opérationnel — SoukPlace

## 1. Objectif

Ce document décrit les procédures de déploiement,
d'exploitation, de supervision et de reprise de SoukPlace
dans un environnement Kubernetes local.

Il contribue à la validation de l'exigence E12.

## 2. Prérequis

- Windows avec PowerShell.
- Git.
- Docker Desktop démarré.
- Minikube.
- kubectl.
- Accès au dépôt GitHub privé.
- Accès aux images Docker Hub.
- Connexion Internet pour le téléchargement des images.

Vérification :

```powershell
git --version
docker version
minikube version
kubectl version --client
```

Java 17 et Maven sont nécessaires pour compiler et tester
le code source localement, mais pas pour déployer
une image Docker déjà construite.

## 3. Récupération du projet

Depuis un nouveau répertoire :

```powershell
git clone https://github.com/chiimen/soukplace.git
cd soukplace
git switch feature/kubernetes-deployment
```

Pour un dépôt déjà cloné :

```powershell
git switch feature/kubernetes-deployment
git pull --ff-only
```

## 4. Démarrage du cluster Kubernetes

```powershell
minikube start --driver=docker --cpus=2 --memory=4096

kubectl get nodes
kubectl get storageclass
```

Résultats attendus :

- Noeud Minikube : Ready.
- StorageClass standard disponible.

## 5. Création des Secrets applicatifs

Cette procédure est destinée à une nouvelle installation.

Ne pas régénérer les secrets d'une installation existante
sans procédure de rotation adaptée.

Le changement du mot de passe PostgreSQL dans Kubernetes
ne modifie pas automatiquement celui de la base existante.

Le changement de la clé MFA peut rendre les données MFA
précédemment chiffrées inutilisables.

Créer le namespace :

```powershell
kubectl apply -f k8s/namespace.yaml
```

Générer les secrets avec un générateur cryptographique :

```powershell
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()

$dbBytes = New-Object byte[] 32
$rng.GetBytes($dbBytes)
$dbPassword = [Convert]::ToBase64String($dbBytes)

$mfaBytes = New-Object byte[] 32
$rng.GetBytes($mfaBytes)
$mfaKey = [Convert]::ToBase64String($mfaBytes)

$rng.Dispose()

kubectl create secret generic soukplace-secret -n soukplace --from-literal="POSTGRES_PASSWORD=$dbPassword" --from-literal="SOUKPLACE_MFA_KEY=$mfaKey"

Remove-Variable dbPassword,mfaKey,dbBytes,mfaBytes,rng
```

Vérifier uniquement l'existence du Secret :

```powershell
kubectl get secret soukplace-secret -n soukplace
```

Ne jamais publier les valeurs des secrets dans GitHub,
les captures d'écran ou les rapports.

Le fichier secret.example.yaml est uniquement un modèle.

## 6. Déploiement de SoukPlace

Si nécessaire, s'authentifier auprès de Docker Hub :

```powershell
docker login
```

Déployer les ressources :

```powershell
kubectl apply -k k8s/
```

Attendre PostgreSQL :

```powershell
kubectl rollout status deployment/postgres -n soukplace --timeout=300s
```

Attendre Mailpit :

```powershell
kubectl rollout status deployment/mailpit -n soukplace --timeout=300s
```

Attendre SoukPlace :

```powershell
kubectl rollout status deployment/soukplace -n soukplace --timeout=300s
```

Vérifier :

```powershell
kubectl get pods -n soukplace
kubectl get svc -n soukplace
kubectl get pvc -n soukplace
```

Résultats attendus :

- SoukPlace : 1/1 Running.
- PostgreSQL : 1/1 Running.
- Mailpit : 1/1 Running.
- postgres-pvc : Bound, 2 Gi.

## 7. Installation de Prometheus

```powershell
kubectl apply -f k8s/monitoring/namespace.yaml

kubectl apply -f k8s/monitoring/prometheus-configmap.yaml

kubectl apply -f k8s/monitoring/prometheus-deployment.yaml

kubectl apply -f k8s/monitoring/prometheus-service.yaml

kubectl rollout status deployment/prometheus -n monitoring --timeout=300s
```

## 8. Installation de Grafana

Pour une nouvelle installation uniquement,
générer le mot de passe administrateur :

```powershell
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()

$bytes = New-Object byte[] 24
$rng.GetBytes($bytes)

$grafanaPassword = [Convert]::ToBase64String($bytes)

$rng.Dispose()

kubectl create secret generic grafana-secret -n monitoring --from-literal="admin-password=$grafanaPassword"
```

Conserver le mot de passe dans un gestionnaire sécurisé
avant de supprimer la variable.

```powershell
Remove-Variable grafanaPassword,bytes,rng
```

Déployer Grafana :

```powershell
kubectl apply -f k8s/monitoring/grafana-datasources.yaml

kubectl apply -f k8s/monitoring/grafana-deployment.yaml

kubectl apply -f k8s/monitoring/grafana-service.yaml

kubectl rollout status deployment/grafana -n monitoring --timeout=300s
```

Vérifier :

```powershell
kubectl get pods -n monitoring
kubectl get svc -n monitoring
```

## 9. Accès aux interfaces

Exécuter chaque commande dans un terminal distinct
et laisser les terminaux ouverts.

### Application SoukPlace

```powershell
kubectl port-forward -n soukplace svc/soukplace 8090:8080
```

URL : http://127.0.0.1:8090

### Mailpit

```powershell
kubectl port-forward -n soukplace svc/mailpit 8026:8025
```

URL : http://127.0.0.1:8026

### Prometheus

```powershell
kubectl port-forward -n monitoring svc/prometheus 9090:9090
```

URL : http://127.0.0.1:9090

### Grafana

```powershell
kubectl port-forward -n monitoring svc/grafana 3000:3000
```

URL : http://127.0.0.1:3000

Utilisateur Grafana : admin.

Utiliser le mot de passe généré lors de l'installation.

## 10. Importation du dashboard Grafana

1. Se connecter à Grafana.
2. Ouvrir Dashboards.
3. Sélectionner New puis Import.
4. Importer le fichier suivant :

k8s/monitoring/dashboards/soukplace-dashboard.json

5. Sélectionner Prometheus comme source de données si demandé.
6. Valider l'importation.

Le dashboard doit contenir six panels :

- Application Status.
- CPU Usage.
- JVM Heap Memory.
- HTTP Requests.
- Response Time P95.
- HTTP 5xx Errors.

## 11. Smoke tests

Les tests suivants vérifient la disponibilité technique
et une fonctionnalité métier essentielle.

Le port-forward SoukPlace doit être actif.

```powershell
$base = "http://127.0.0.1:8090"

$health = Invoke-RestMethod "$base/actuator/health"

if ($health.status -eq "UP") {
    Write-Host "[PASS] Application Health : UP" -ForegroundColor Green
} else {
    throw "[FAIL] Application Health"
}

$response = Invoke-RestMethod "$base/api/stands"
$stands = @($response.value)

if ($stands.Count -eq 12) {
    Write-Host "[PASS] API Stands : 12/12" -ForegroundColor Green
} else {
    throw "[FAIL] API Stands : $($stands.Count)/12"
}
```

## 12. Vérification de l'image déployée

```powershell
kubectl get deployment soukplace -n soukplace -o jsonpath='{.spec.template.spec.containers[0].image}'
```

Référence attendue pour la version Monitoring :

imenchi/soukplace@sha256:ff800c844713aa57e9552c9460aaf924d562d715320e4ff706bb74b166925500

Vérifier également l'image réellement utilisée par le Pod :

```powershell
kubectl get pods -n soukplace -l app=soukplace -o "custom-columns=NAME:.metadata.name,IMAGE:.spec.containers[0].image,IMAGE_ID:.status.containerStatuses[0].imageID"
```

## 13. Vérification de la supervision

Vérifier les métriques applicatives :

```powershell
curl.exe -i http://127.0.0.1:8090/actuator/prometheus
```

Résultat attendu : HTTP 200 et métriques Prometheus.

Ouvrir :

http://127.0.0.1:9090/targets

Résultats attendus :

- prometheus : UP.
- soukplace : UP.

Vérifier ensuite les six panels dans Grafana.

## 14. Test de déclenchement d'une alerte

Ce test provoque volontairement une indisponibilité.

Il doit uniquement être réalisé dans un environnement
de démonstration ou de test autorisé.

Ouvrir :

http://127.0.0.1:9090/alerts

Arrêter temporairement SoukPlace :

```powershell
kubectl scale deployment/soukplace --replicas=0 -n soukplace
```

Attendre environ 60 secondes et vérifier :

- Cible SoukPlace : DOWN.
- Alerte SoukPlaceDown : FIRING.

Prendre une capture d'écran.

Rétablir immédiatement le service :

```powershell
kubectl scale deployment/soukplace --replicas=1 -n soukplace

kubectl rollout status deployment/soukplace -n soukplace --timeout=300s
```

Vérifier ensuite :

- Cible SoukPlace : UP.
- Alerte SoukPlaceDown : INACTIVE.
- Pod SoukPlace : Running.

Relancer le port-forward applicatif si nécessaire.

## 15. Mise à jour applicative

Récupérer le digest fourni par Jenkins après un build réussi.

```powershell
$newImage = Read-Host "Digest complet de l'image Docker"

kubectl set image deployment/soukplace "soukplace=$newImage" -n soukplace

kubectl rollout status deployment/soukplace -n soukplace --timeout=300s
```

Exécuter les smoke tests.

Si la mise à jour est validée, actualiser la référence
dans k8s/app-deployment.yaml puis effectuer un commit Git.

Ne pas utiliser le tag latest pour la livraison.

## 16. Rollback Kubernetes

Consulter l'historique :

```powershell
kubectl rollout history deployment/soukplace -n soukplace
```

Restaurer la révision précédente :

```powershell
kubectl rollout undo deployment/soukplace -n soukplace

kubectl rollout status deployment/soukplace -n soukplace --timeout=300s
```

Vérifier :

```powershell
kubectl get pods -n soukplace
```

Relancer le port-forward si nécessaire,
puis exécuter les smoke tests.

Le rollback applicatif ne restaure pas automatiquement
les données ni les migrations PostgreSQL.

## 17. Sauvegarde PostgreSQL

Procédure proposée, non encore validée expérimentalement.

Créer un dossier local hors du dépôt Git :

```powershell
$backupDir = "$HOME\SoukPlace-backups"

New-Item -ItemType Directory -Force -Path $backupDir
```

Créer une sauvegarde au format PostgreSQL custom :

```powershell
kubectl exec -n soukplace deployment/postgres -- pg_dump -U soukplace -d soukplace -Fc -f /tmp/soukplace.dump
```

Récupérer le nom du Pod :

```powershell
$pgPod = kubectl get pods -n soukplace -l app=postgres -o jsonpath='{.items[0].metadata.name}'
```

Copier la sauvegarde localement :

```powershell
kubectl cp "soukplace/${pgPod}:/tmp/soukplace.dump" "$backupDir\soukplace.dump"

Get-Item "$backupDir\soukplace.dump"
```

Vérifier le code de retour de chaque commande.

Supprimer le fichier temporaire après copie réussie :

```powershell
kubectl exec -n soukplace deployment/postgres -- rm -f /tmp/soukplace.dump
```

La sauvegarde peut contenir des données sensibles.
Elle doit être protégée et ne jamais être publiée dans Git.

## 18. Restauration PostgreSQL

Procédure proposée, non encore testée.

La restauration doit être réalisée dans une base distincte
afin de ne pas écraser les données de démonstration.

Créer une base de test qui n'existe pas encore :

```powershell
kubectl exec -n soukplace deployment/postgres -- createdb -U soukplace soukplace_restore
```

Copier la sauvegarde :

```powershell
kubectl cp "$backupDir\soukplace.dump" "soukplace/${pgPod}:/tmp/soukplace.dump"
```

Restaurer :

```powershell
kubectl exec -n soukplace deployment/postgres -- pg_restore -U soukplace -d soukplace_restore --no-owner --exit-on-error /tmp/soukplace.dump
```

Vérifier les tables restaurées :

```powershell
kubectl exec -n soukplace deployment/postgres -- psql -U soukplace -d soukplace_restore -c "\dt"
```

Comparer également les données restaurées avec la source.

Ne pas considérer une restauration comme validée
sur la seule présence des tables.

## 19. Dépannage

### 19.1 ImagePullBackOff

```powershell
kubectl get pods -n soukplace
kubectl describe pod NOM_DU_POD -n soukplace
```

Causes possibles :

- Image inexistante.
- Erreur réseau.
- Authentification Docker Hub.
- Timeout de téléchargement.

Pour PostgreSQL :

```powershell
docker pull postgres:17
minikube image load postgres:17

kubectl rollout restart deployment/postgres -n soukplace

kubectl rollout status deployment/postgres -n soukplace --timeout=300s
```

### 19.2 CrashLoopBackOff

Consulter les logs :

```powershell
kubectl logs deployment/soukplace -n soukplace --tail=100

kubectl logs deployment/soukplace -n soukplace --previous
```

Vérifier :

- Disponibilité PostgreSQL.
- Existence du Secret.
- Configuration JDBC.
- Erreurs Flyway.
- Ressources disponibles.

Si PostgreSQL n'est pas encore disponible :

```powershell
kubectl scale deployment/soukplace --replicas=0 -n soukplace

kubectl rollout status deployment/postgres -n soukplace --timeout=300s

kubectl scale deployment/soukplace --replicas=1 -n soukplace

kubectl rollout status deployment/soukplace -n soukplace --timeout=300s
```

### 19.3 Prometheus DOWN

```powershell
kubectl get pods -n monitoring

kubectl logs deployment/prometheus -n monitoring --tail=100
```

Vérifier l'endpoint /actuator/prometheus,
la configuration Spring Security et le digest de l'image.

Une réponse HTML ou une redirection vers /login
peut indiquer une image ancienne ou une configuration
de sécurité inadaptée.

### 19.4 Grafana sans données

Vérifier :

- Disponibilité Prometheus.
- Source de données Grafana.
- Requêtes PromQL.
- Intervalle temporel du dashboard.
- Disponibilité de la cible SoukPlace.

### 19.5 Port-forward interrompu

Le remplacement d'un Pod peut interrompre le port-forward.

Arrêter l'ancien port-forward avec CTRL+C,
puis relancer la commande correspondante.

### 19.6 Diagnostic général

```powershell
kubectl get pods -A

kubectl get events -n soukplace --sort-by=.lastTimestamp

kubectl get events -n monitoring --sort-by=.lastTimestamp

kubectl get pvc -n soukplace

minikube status
```

## 20. Arrêt et redémarrage

Arrêter les port-forwards avec CTRL+C.

Arrêter Minikube :

```powershell
minikube stop
```

Redémarrer :

```powershell
minikube start

kubectl get pods -n soukplace
kubectl get pods -n monitoring
```

Relancer les port-forwards nécessaires.

Ne pas utiliser minikube delete pour un simple arrêt.

La suppression du cluster ou du PVC peut entraîner
la perte des données PostgreSQL.

## 21. Checklist avant la soutenance

- [ ] Docker Desktop opérationnel.
- [ ] Minikube démarré.
- [ ] Noeud Kubernetes Ready.
- [ ] Cinq Pods applicatifs et de supervision Running.
- [ ] PVC PostgreSQL Bound.
- [ ] Image Jenkins correcte.
- [ ] Smoke tests réussis.
- [ ] Application accessible.
- [ ] Mailpit accessible.
- [ ] Prometheus UP.
- [ ] Grafana accessible.
- [ ] Dashboard chargé.
- [ ] Alerte SoukPlaceDown INACTIVE.
- [ ] Captures de validation disponibles.
- [ ] Dépôt Git synchronisé.

## 22. Limites

Les procédures de déploiement, de persistance,
de smoke tests et de rollback ont été réalisées
dans l'environnement de développement.

Le déclenchement et la résolution de l'alerte
ont été confirmés par l'opératrice.

La reproductibilité complète depuis un clone neuf
reste à démontrer.

La procédure de sauvegarde et restauration PostgreSQL
est documentée mais non encore validée.

Prometheus et Grafana utilisent un stockage temporaire.

Le cluster Minikube ne constitue pas une infrastructure
de production hautement disponible.

## 23. Documents associés

- KUBERNETES.md
- MONITORING.md
- VALIDATION.md
- BINOME.md
- DEMONSTRATION.md
