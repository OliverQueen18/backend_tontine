# Backend Tontine Marché

API REST Spring Boot 3 (Java 21) pour la gestion multi-agences des tontines de marché.

## Déploiement de production depuis Jenkins

Utiliser un job Pipeline depuis Git sur `main`, avec le fichier `Jenkinsfile` de ce dépôt. Après la première exécution de la version mise à jour, ouvrir **Build with Parameters**. Activer `PUSH_DOCKER` et `DEPLOY_VPS`, puis choisir `ENV=prod`. Par défaut, le déploiement est désactivé. Pour mettre à jour les deux applications, déployer le backend puis le frontend.

### Configuration initiale

- Agent Jenkins Linux avec Git, Docker, Bash, SSH et le plugin Credentials Binding. L’agent doit connaître la clé d’hôte SSH vérifiée de `tontine-marche.com` dans son fichier `known_hosts`.
- Utiliser les identifiants Jenkins `dockerhub-credentials` (utilisateur et jeton Docker Hub) et `ssh-server-credentials` (utilisateur SSH du VPS et clé privée utilisable en mode non interactif). Ajouter les deux secrets de type Secret text `tontine-db-password` et `tontine-jwt-secret`, identiques aux valeurs de production.
- Sur le VPS, le compte SSH doit pouvoir utiliser Docker Compose v2, Bash et flock, lire `/home/adminubuntu/OliveApps/docker-compose.yml` et `.env`, écrire dans ce dossier et télécharger les images Docker Hub. Le script cible la pile OliveApps déjà en service avec les noms `backend-tontine`, `frontend-tontine` et `postgres-tontine`. Conserver le même chemin de stockage des fichiers que sur le serveur actuel dans `TONTINE_UPLOAD_HOST_PATH`.
- Réserver les droits de modification du pipeline, de publication sur main et d’utilisation des identifiants aux administrateurs autorisés.

### Contrôles

Le job utilise le numéro de build et vérifie l’identifiant de l’image. Un verrou commun aux deux jobs empêche les redémarrages simultanés. Avant le remplacement, le job sauvegarde PostgreSQL dans `backups/` et contrôle la liste des objets de l’archive. Prévoir une politique de rétention et des tests de restauration. Le job recharge Nginx après le démarrage de l’API. Seul le service `backend-tontine` est recréé. L’image est imposée pour cette exécution de Compose, même si le fichier du VPS utilise `latest`. Une commande Compose manuelle ultérieure réutilisera la version configurée sur le VPS.

Jenkins vérifie la page d’accueil et `/api/public/content` à travers le Nginx interne. En cas d’échec lors de l’activation, il tente de restaurer l’image précédente et marque le build en échec. La base n’est jamais restaurée automatiquement. Après succès, vérifier également l’accès public HTTPS.

## Démarrage

```bash
mvn spring-boot:run
```

PostgreSQL requis. Créer la base avant le démarrage :

```sql
CREATE DATABASE "BD_TONTINE";
```

Connexion par défaut :
- Base : `BD_TONTINE`
- User : `oservices`
- Password : `Services@2025*!`
- Host : `localhost:5432`

Les tables et données de démo sont créées automatiquement au démarrage (`ddl-auto: update`).

- API : http://localhost:8081/api
- Swagger : http://localhost:8081/swagger-ui.html

Variables optionnelles : `DATABASE_URL`, `DATABASE_USER`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`, `CORS_ORIGINS`.
