# Supervision et Monitoring — SoukPlace

## 1. Objectif

Mettre en place une supervision applicative permettant de :

- Surveiller la disponibilité de SoukPlace.
- Observer la consommation des ressources applicatives.
- Mesurer les performances HTTP.
- Détecter les erreurs serveur.
- Déclencher une alerte en cas d'indisponibilité.
- Visualiser les métriques dans Grafana.

Cette réalisation répond à l'exigence E10 du projet DevOps.

## 2. Technologies utilisées

| Technologie | Version | Rôle |
|---|---|---|
| Spring Boot Actuator | 3.5.14 | Exposition des métriques |
| Micrometer | Gérée par Spring Boot | Instrumentation applicative |
| Prometheus | 3.5.0 | Collecte et stockage des métriques |
| Grafana | 12.1.0 | Visualisation des métriques |
| Kubernetes | Minikube | Déploiement des composants |

## 3. Architecture de supervision

SoukPlace expose ses métriques via Spring Boot Actuator.

Endpoint :

/actuator/prometheus

Prometheus interroge périodiquement cet endpoint via
le réseau interne Kubernetes.

Grafana utilise Prometheus comme source de données.

Les composants de supervision sont isolés dans le
namespace monitoring.

Flux de supervision :

SoukPlace / Micrometer
        |
        v
Prometheus
        |
        v
Grafana

Prometheus évalue également les règles d'alerte.

## 4. Instrumentation Spring Boot

La dépendance suivante a été ajoutée au fichier pom.xml :

io.micrometer:micrometer-registry-prometheus

Configuration application.properties :

spring.application.name=soukplace
management.endpoints.web.exposure.include=health,prometheus
management.endpoint.health.probes.enabled=true
management.metrics.tags.application=soukplace
management.metrics.distribution.percentiles-histogram.http.server.requests=true

La configuration Spring Security autorise l'accès
à /actuator/prometheus pour la supervision locale.

En production, cet accès devra être davantage restreint.

## 5. Configuration Prometheus

- Namespace : monitoring
- Service : prometheus
- Port : 9090
- Intervalle de collecte : 15 secondes
- Intervalle d'évaluation : 15 secondes
- Rétention configurée : 7 jours
- Job applicatif : soukplace

Cible interne :

soukplace.soukplace.svc.cluster.local:8080

Chemin de collecte :

/actuator/prometheus

Les deux cibles Prometheus et SoukPlace ont été
observées avec le statut UP.

## 6. Configuration Grafana

- Namespace : monitoring
- Service : grafana
- Port : 3000
- Authentification administrateur activée.
- Inscription publique désactivée.
- Mot de passe stocké dans un Secret Kubernetes.

La source de données Prometheus est provisionnée
automatiquement via une ConfigMap.

URL interne :

http://prometheus.monitoring.svc.cluster.local:9090

## 7. Dashboard applicatif

Nom :

SoukPlace - Application Monitoring

Le dashboard contient six panels.

### 7.1 Application Status

Type : Stat

Requête PromQL :

up{job="soukplace"}

Interprétation :

- 1 : UP, collecte réussie.
- 0 : DOWN, collecte impossible.

Cette métrique mesure la disponibilité de la cible
Prometheus et non toutes les fonctionnalités métier.

### 7.2 CPU Usage

Type : Gauge

Requête PromQL :

process_cpu_usage{job="soukplace"} * 100

Unité : pourcentage.

Seuils indicatifs :

- Vert : inférieur à 60 %.
- Jaune : de 60 % à moins de 85 %.
- Rouge : à partir de 85 %.

Cette métrique représente l'utilisation CPU du processus
applicatif et non celle de l'ensemble du cluster.

### 7.3 JVM Heap Memory

Type : Time series

Requête PromQL :

sum(jvm_memory_used_bytes{job="soukplace",area="heap"})

Unité : octets, affichés automatiquement en MiB.

Objectif : observer l'évolution de la mémoire Heap Java.

### 7.4 HTTP Requests

Type : Time series

Requête PromQL :

sum(rate(http_server_requests_seconds_count{job="soukplace"}[1m]))

Unité : requêtes par seconde.

Objectif : observer le trafic HTTP reçu par l'application.

Les requêtes techniques peuvent être incluses dans ce calcul.

### 7.5 Response Time P95

Type : Time series

Requête PromQL :

histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{job="soukplace"}[1m])))

Unité : secondes.

Seuils indicatifs :

- Avertissement : 0,5 seconde.
- Critique : 1 seconde.

Le percentile P95 estime la durée sous laquelle
95 % des requêtes sont traitées.

### 7.6 HTTP 5xx Errors

Type : Stat

Requête PromQL :

sum(increase(http_server_requests_seconds_count{job="soukplace",status=~"5.."}[5m])) or (0 * (max(up{job="soukplace"}) == 1))

Objectif : estimer le nombre d'erreurs serveur HTTP 5xx
sur les cinq dernières minutes.

Seuils indicatifs :

- Avertissement : 1 erreur.
- Critique : 5 erreurs.

L'absence de données pendant une panne ne doit pas
être interprétée comme une absence d'erreurs.

## 8. Alerting Prometheus

Nom de l'alerte :

SoukPlaceDown

Expression PromQL :

up{job="soukplace"} == 0

Durée : 30 secondes.

Sévérité : critical.

L'alerte détecte une impossibilité persistante
de collecter les métriques de SoukPlace.

Les états possibles sont :

- INACTIVE : condition non satisfaite.
- PENDING : condition satisfaite depuis moins de 30 secondes.
- FIRING : condition satisfaite pendant la durée requise.

## 9. Scénario de validation de l'alerte

Arrêt volontaire de l'application :

kubectl scale deployment/soukplace --replicas=0 -n soukplace

Après le délai de collecte et d'évaluation,
Prometheus doit détecter la cible DOWN et déclencher
l'alerte SoukPlaceDown.

Rétablissement de l'application :

kubectl scale deployment/soukplace --replicas=1 -n soukplace

kubectl rollout status deployment/soukplace -n soukplace --timeout=300s

Après le rétablissement de la collecte,
l'alerte doit revenir à l'état INACTIVE.

Le déclenchement et la résolution ont été confirmés
par l'opératrice du test.

Les captures correspondantes restent à joindre
au dossier de preuves.

## 10. Résultats de validation

| Test | Résultat |
|---|---|
| Déploiement Prometheus | Running |
| Déploiement Grafana | Running |
| Collecte des métriques SoukPlace | UP |
| Source de données Grafana | Opérationnelle |
| Dashboard applicatif | 6 panels configurés |
| Déclenchement de l'alerte | Confirmé, capture à joindre |
| Résolution de l'alerte | Confirmée, capture à joindre |
| Export JSON | Réalisé |
| Publication GitHub | Réalisée |
| État final des Pods de supervision | 2/2 Running |

## 11. Accès aux interfaces

Prometheus :

kubectl port-forward -n monitoring svc/prometheus 9090:9090

http://127.0.0.1:9090

Grafana :

kubectl port-forward -n monitoring svc/grafana 3000:3000

http://127.0.0.1:3000

Chaque port-forward doit être exécuté dans un
terminal distinct laissé ouvert.

## 12. Incident rencontré et résolution

L'ancienne image applicative ne disposait pas de
l'instrumentation Prometheus nécessaire.

La collecte échouait avec une réponse HTML
au lieu des métriques attendues.

La résolution a consisté à :

1. Ajouter Micrometer Prometheus.
2. Configurer Spring Boot Actuator.
3. Adapter Spring Security.
4. Exécuter les tests Maven.
5. Publier une nouvelle image via Jenkins.
6. Déployer cette image dans Kubernetes.
7. Vérifier la collecte Prometheus.

La cible SoukPlace est ensuite passée à l'état UP.

## 13. Traçabilité Git

Branche :

feature/kubernetes-deployment

Commits :

- 3b1e5b4 : intégration Micrometer.
- 3d9e938 : déploiement Prometheus et Grafana.
- a8945f2 : export du dashboard et nouvelle image Jenkins.

Image applicative :

imenchi/soukplace@sha256:ff800c844713aa57e9552c9460aaf924d562d715320e4ff706bb74b166925500

Dashboard exporté :

k8s/monitoring/dashboards/soukplace-dashboard.json

## 14. Sécurité

- Authentification Grafana activée.
- Mot de passe administrateur dans un Secret Kubernetes.
- Aucun mot de passe réel publié dans Git.
- Services internes de type ClusterIP.
- Accès local via port-forward.
- Séparation des namespaces applicatif et monitoring.

## 15. Limites et améliorations

- Stockage Prometheus et Grafana temporaire avec emptyDir.
- Perte possible de l'historique lors du remplacement des Pods.
- Dashboard restaurable à partir du fichier JSON exporté.
- Import automatique du dashboard non configuré.
- Absence d'Alertmanager et de notifications externes.
- Seuils de performance indicatifs, non issus d'un test de charge.
- Supervision applicative, sans supervision exhaustive du cluster.
- Endpoint Prometheus à protéger davantage en production.

Améliorations futures :

- Ajouter des PVC pour Prometheus et Grafana.
- Provisionner automatiquement le dashboard.
- Intégrer Alertmanager.
- Ajouter une supervision des ressources Kubernetes.
- Définir des seuils à partir de tests de performance.
- Restreindre les flux réseau de supervision.

## 16. Conclusion

La supervision de SoukPlace est opérationnelle dans Minikube.

Prometheus collecte les métriques applicatives et Grafana
permet de visualiser la disponibilité, les ressources
et les performances HTTP.

Une règle d'alerte permet de détecter une interruption
persistante de la collecte.

Les objectifs techniques locaux de l'exigence E10
sont réalisés, sous réserve de compléter les preuves
documentaires du test d'alerte.
