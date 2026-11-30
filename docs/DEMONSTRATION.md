# Scénario de démonstration — SoukPlace

## 1. Objectif

Présenter une chaîne DevOps complète, depuis le code source
jusqu'au déploiement Kubernetes et à la supervision applicative.

## 2. Répartition du temps

| Séquence | Durée | Responsable |
|---|---|---|
| Présentation du projet | 3 min | Binôme |
| CI et tests | 4 min | Imen |
| Qualité et livraison | 3 min | Imen |
| Déploiement Kubernetes | 3 min | Nargess |
| Supervision et conclusion | 2 min | Nargess |
| Questions du jury | 5 min | Binôme |

## 3. Préparation avant la soutenance

Démarrer Docker Desktop et Minikube.

Vérifier :

```powershell
minikube status
kubectl get nodes
kubectl get pods -n soukplace
kubectl get pods -n monitoring
kubectl get pvc -n soukplace
```

Préparer quatre terminaux avec les port-forwards actifs :

```powershell
kubectl port-forward -n soukplace svc/soukplace 8090:8080
```

```powershell
kubectl port-forward -n soukplace svc/mailpit 8026:8025
```

```powershell
kubectl port-forward -n monitoring svc/prometheus 9090:9090
```

```powershell
kubectl port-forward -n monitoring svc/grafana 3000:3000
```

Préparer les onglets du navigateur :

- SoukPlace : http://127.0.0.1:8090
- Mailpit : http://127.0.0.1:8026
- Prometheus Targets : http://127.0.0.1:9090/targets
- Prometheus Alerts : http://127.0.0.1:9090/alerts
- Grafana : http://127.0.0.1:3000
- GitHub : branche feature/kubernetes-deployment

Se connecter à Grafana avant le passage.

Vérifier que le dashboard SoukPlace est disponible.

## 4. Démonstration Kubernetes — 3 minutes

### Séquence 1 : transition depuis Jenkins

Durée indicative : 20 secondes.

Speech :

Après la construction, les tests et la publication de notre
image Docker par Jenkins, nous passons à son déploiement
dans Kubernetes. Nous utilisons Minikube pour disposer
d'un environnement d'orchestration local et reproductible.

### Séquence 2 : état du cluster

Durée indicative : 40 secondes.

Commandes :

```powershell
kubectl get nodes
kubectl get pods -n soukplace
kubectl get svc -n soukplace
kubectl get pvc -n soukplace
```

Speech :

Notre application est répartie en trois composants :
SoukPlace, PostgreSQL et Mailpit.

Chaque composant dispose de son propre Deployment et Service.
La configuration est externalisée dans une ConfigMap,
tandis que les informations sensibles sont gérées par
des Secrets Kubernetes.

PostgreSQL dispose d'un volume persistant de 2 Gi,
ce qui permet de conserver les données après le
remplacement de son Pod.

### Séquence 3 : traçabilité de l'image

Durée indicative : 30 secondes.

Commande :

```powershell
kubectl get pods -n soukplace -l app=soukplace -o "custom-columns=NAME:.metadata.name,IMAGE:.spec.containers[0].image,IMAGE_ID:.status.containerStatuses[0].imageID"
```

Speech :

L'image déployée est celle construite et publiée par Jenkins.
Nous utilisons son digest plutôt qu'un tag mutable afin
d'identifier précisément la version déployée.

### Séquence 4 : smoke tests

Durée indicative : 50 secondes.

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
    throw "[FAIL] API Stands"
}
```

Speech :

Nous réalisons deux smoke tests après le déploiement.
Le premier vérifie la santé de l'application.
Le second vérifie une fonctionnalité métier essentielle :
la récupération des douze stands du marché.

### Séquence 5 : persistance et rollback

Durée indicative : 40 secondes.

Présenter les captures des tests précédemment réalisés.

Speech :

Nous avons également testé la persistance PostgreSQL
en redémarrant son Deployment et en vérifiant que
les données étaient toujours présentes.

Un déploiement volontairement défectueux a ensuite
permis de tester le mécanisme de rollback Kubernetes.
Nous avons restauré la version précédente et vérifié
le rétablissement du service.

Ces tests sont documentés dans notre dépôt GitHub.

## 5. Démonstration Monitoring — 2 minutes

### Séquence 1 : Prometheus

Durée indicative : 25 secondes.

Ouvrir :

http://127.0.0.1:9090/targets

Speech :

Pour assurer l'observabilité de SoukPlace, nous avons
intégré Micrometer et Spring Boot Actuator.

Prometheus collecte les métriques applicatives
toutes les quinze secondes.

Nous pouvons constater que la cible SoukPlace est UP.

### Séquence 2 : Grafana

Durée indicative : 40 secondes.

Afficher le dashboard SoukPlace - Application Monitoring.

Présenter les six panels :

- Disponibilité de la cible.
- Utilisation CPU.
- Mémoire Heap JVM.
- Nombre de requêtes HTTP par seconde.
- Temps de réponse P95.
- Erreurs HTTP 5xx.

Speech :

Grafana centralise les indicateurs de disponibilité,
de consommation des ressources et de performance.

Le dashboard nous permet de détecter rapidement
un comportement anormal de l'application.

### Séquence 3 : Alerting

Durée indicative : 30 secondes.

Afficher les captures de l'alerte SoukPlaceDown :

- Etat FIRING pendant l'indisponibilité.
- Etat INACTIVE après rétablissement.

Speech :

Nous avons configuré une règle d'alerte qui détecte
une interruption de la collecte pendant trente secondes.

Pour la tester, nous avons volontairement arrêté
le Deployment SoukPlace, puis rétabli le service.

L'alerte permet ainsi de signaler une indisponibilité
persistante de la cible supervisée.

### Séquence 4 : Conclusion

Durée indicative : 25 secondes.

Speech :

Notre projet couvre les principales étapes du cycle DevOps :
versionnement, intégration continue, tests, contrôle qualité,
livraison, déploiement et supervision.

SoukPlace dispose ainsi d'une chaîne de livraison traçable,
d'un déploiement reproductible et de mécanismes
de surveillance et de reprise.

Notre environnement reste un laboratoire local,
qui pourra évoluer vers une infrastructure de production.

Merci pour votre attention.

## 6. Démonstration complémentaire sur demande du jury

### Génération de trafic HTTP

```powershell
1..30 | ForEach-Object {
    Invoke-RestMethod "http://127.0.0.1:8090/api/stands" | Out-Null
    Start-Sleep -Milliseconds 500
}
```

Observer le panel HTTP Requests dans Grafana.

### Déclenchement réel de l'alerte

Uniquement si le jury le demande et si le temps le permet.

```powershell
kubectl scale deployment/soukplace --replicas=0 -n soukplace
```

Attendre environ 60 secondes.

Observer Prometheus Targets et Alerts.

Rétablir immédiatement l'application :

```powershell
kubectl scale deployment/soukplace --replicas=1 -n soukplace

kubectl rollout status deployment/soukplace -n soukplace --timeout=300s
```

Relancer le port-forward applicatif si nécessaire.

Vérifier le retour de la cible UP et de l'alerte INACTIVE.

### Historique du déploiement

```powershell
kubectl rollout history deployment/soukplace -n soukplace
```

## 7. Questions possibles du jury

### Pourquoi Kubernetes alors que Docker Compose fonctionne ?

Docker Compose facilite l'exécution locale de plusieurs
conteneurs. Kubernetes ajoute des mécanismes d'orchestration,
de gestion des déploiements, de reprise et de mise à l'échelle.

### Quelle est la différence entre un Pod et un Deployment ?

Le Pod héberge un ou plusieurs conteneurs.
Le Deployment gère leur état souhaité, leurs répliques
et leurs mises à jour.

### Quel est le rôle d'un Service ?

Il fournit un point d'accès réseau stable aux Pods,
même lorsque ceux-ci sont remplacés.

### Pourquoi utiliser un PVC ?

Pour dissocier les données PostgreSQL du cycle de vie
du Pod et conserver les données après son remplacement.

### Quelle est la différence entre ConfigMap et Secret ?

La ConfigMap contient les paramètres non sensibles.
Le Secret contient les informations sensibles.
Un Secret Kubernetes n'est pas automatiquement
chiffré au repos dans toutes les configurations.

### Pourquoi utiliser un digest Docker ?

Le digest identifie le contenu exact de l'image,
contrairement à un tag qui peut être modifié.

### Quelle est la différence entre les trois probes ?

Startup : vérifie que l'application a terminé son démarrage.

Readiness : détermine si le Pod peut recevoir du trafic.

Liveness : détecte un conteneur nécessitant un redémarrage.

### Quel est le rôle de Prometheus ?

Collecter les métriques, les stocker, permettre
leur interrogation et évaluer les règles d'alerte.

### Quel est le rôle de Grafana ?

Interroger les sources de données et visualiser
les métriques dans des dashboards.

### Quelle est la différence entre monitoring et alerting ?

Le monitoring permet d'observer l'état du système.
L'alerting signale automatiquement une condition anormale.

### Qu'est-ce que le P95 ?

Le 95e percentile estime la durée sous laquelle
95 % des requêtes observées sont traitées.

### Le projet est-il hautement disponible ?

Non. Minikube utilise un seul noeud et notre application
possède une seule réplique. Nous démontrons les mécanismes
d'orchestration dans un environnement pédagogique.

### Les données Grafana sont-elles persistantes ?

Non. Le stockage est temporaire. Le dashboard a cependant
été exporté en JSON pour permettre sa restauration.

### Avez-vous testé une restauration PostgreSQL ?

Nous avons validé la persistance après remplacement du Pod.
La procédure de sauvegarde-restauration est documentée,
mais sa validation expérimentale reste à réaliser.

## 8. Plan de secours

Si un incident survient pendant la soutenance :

- Consulter le Runbook.
- Présenter les captures des tests précédents.
- Expliquer la cause de l'incident si elle est identifiée.
- Ne pas présenter un test échoué comme réussi.
- Ne pas supprimer le cluster ou le PVC.
- Ne pas reconstruire toute l'infrastructure pendant le passage.

## 9. Preuves à préparer

- Etat des noeuds Kubernetes.
- Trois Pods applicatifs Running.
- Deux Pods de supervision Running.
- PVC PostgreSQL Bound.
- Digest de l'image déployée.
- Smoke tests réussis.
- Persistance PostgreSQL avant et après redémarrage.
- Rollback réussi.
- Prometheus Targets UP.
- Dashboard Grafana complet.
- Alerte FIRING.
- Alerte INACTIVE.
- Historique Git et commit du dashboard.

## 10. Limites

Le test d'alerte a été confirmé par l'opératrice,
mais les captures doivent être vérifiées et jointes.

Les smoke tests doivent être rejoués sur l'image finale
avant la soutenance.

La sauvegarde-restauration PostgreSQL et la reproductibilité
depuis un clone neuf restent à valider.

Le scénario chronométré doit être répété avec le binôme.
