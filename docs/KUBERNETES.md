# Déploiement Kubernetes — SoukPlace

## 1. Objectif

Déployer SoukPlace dans un cluster Kubernetes local avec Minikube,
en assurant la gestion de la configuration, la persistance des
données, la vérification de santé et la possibilité de rollback.

## 2. Environnement technique

- Minikube avec driver Docker
- Kubernetes
- kubectl
- Spring Boot et Java 17
- PostgreSQL 17
- Mailpit
- Docker Hub
- GitHub et Jenkins

## 3. Architecture

Le namespace soukplace contient :

| Composant | Ressource | Port |
|---|---|---|
| SoukPlace | Deployment et Service | 8080 |
| PostgreSQL | Deployment et Service | 5432 |
| Mailpit | Deployment et Service | 1025 et 8025 |

Les services Kubernetes utilisent le type ClusterIP.
Les accès locaux sont réalisés avec kubectl port-forward.

## 4. Gestion de la configuration

Les paramètres non sensibles sont stockés dans une ConfigMap.

Les mots de passe et la clé MFA sont stockés dans un Secret
Kubernetes créé localement.

Le fichier secret.example.yaml contient uniquement un exemple.
Les véritables secrets ne sont pas publiés dans GitHub.

## 5. Persistance PostgreSQL

PostgreSQL utilise un PersistentVolumeClaim :

- Nom : postgres-pvc
- Capacité : 2 Gi
- Mode : ReadWriteOnce
- StorageClass : standard
- Statut vérifié : Bound

Un enregistrement de test a été inséré dans PostgreSQL.
Après redémarrage du Deployment PostgreSQL, cet enregistrement
était toujours disponible.

La persistance des données après remplacement du Pod est validée.

## 6. Image Docker

L'image applicative est construite par Jenkins et publiée
dans Docker Hub.

Commit source :

3b1e5b4d646cf160d209deac1f9e9d167a5a4dbe

Tag :

imenchi/soukplace:0.1.0-SNAPSHOT-3b1e5b4d646c

Image déployée :

imenchi/soukplace@sha256:ff800c844713aa57e9552c9460aaf924d562d715320e4ff706bb74b166925500

Le digest garantit l'identification exacte de l'image déployée.

## 7. Vérification de santé

Le Deployment applicatif utilise :

- Startup probe
- Readiness probe
- Liveness probe

Spring Boot Actuator expose l'endpoint /actuator/health.

PostgreSQL utilise pg_isready pour vérifier sa disponibilité.

## 8. Tests réalisés

| Test | Résultat |
|---|---|
| Déploiement des composants | Réussi |
| Endpoint de santé | UP |
| Lecture des stands | 12 stands sur 12 |
| Persistance PostgreSQL | Réussi |
| Rollback Kubernetes | Réussi |
| État final des Pods applicatifs | 3/3 Running |

Les smoke tests et le rollback ont été réalisés sur la
première image Jenkins déployée.

La nouvelle image intégrant Micrometer a ensuite été déployée
et sa collecte Prometheus a été vérifiée.

## 9. Test de rollback

Une référence d'image volontairement inexistante a été utilisée
pour simuler un déploiement défectueux.

Le rollout n'a pas abouti dans le délai prévu.

La commande kubectl rollout undo a permis de restaurer
la référence de l'image précédente.

La disponibilité de l'application a ensuite été vérifiée.

## 10. Incident rencontré et résolution

Lors du premier déploiement, PostgreSQL rencontrait une erreur
ImagePullBackOff liée au téléchargement de son image.

L'application ne pouvait donc pas établir sa connexion
à la base de données.

La résolution a consisté à télécharger l'image PostgreSQL,
relancer son Deployment, attendre sa disponibilité,
puis redémarrer l'application.

## 11. Sécurité

- Séparation de la configuration et des secrets.
- Services internes de type ClusterIP.
- Conteneur applicatif exécuté sans privilèges root.
- Suppression des capacités Linux du conteneur applicatif.
- Limitation des ressources applicatives.
- Image applicative identifiée par digest.

## 12. Limites

- Cluster Minikube local à un seul noeud.
- Une seule réplique applicative.
- Absence de haute disponibilité en production.
- Persistance locale dépendante du cluster Minikube.
- Pas de sauvegarde et restauration PostgreSQL démontrées.
- Les Secrets Kubernetes nécessiteraient une protection
  supplémentaire dans un environnement de production.

## 13. Références Git

Branche : feature/kubernetes-deployment

- d889893 : manifests Kubernetes.
- 3b1e5b4 : intégration Micrometer.
- 3d9e938 : déploiement Prometheus et Grafana.
- a8945f2 : dashboard Grafana et nouvelle image Jenkins.

## 14. Conclusion

Le déploiement Kubernetes local de SoukPlace est opérationnel.

Les tests de santé, de lecture des stands, de persistance
PostgreSQL et de rollback ont été réalisés avec succès.

Les résultats valident les objectifs techniques locaux
de l'exigence E09.
