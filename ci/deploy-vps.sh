#!/usr/bin/env bash
# Streamed over SSH by Jenkins. No secrets are written to disk.
set -euo pipefail
umask 077
cd /home/adminubuntu/OliveApps
exec 9>.tontine-deploy.lock
flock -w 300 9 || { echo "Un déploiement est déjà en cours" >&2; exit 1; }

[[ $service == backend-tontine || $service == frontend-tontine ]]
[[ $build =~ ^[0-9]+$ && $expected =~ ^sha256:[0-9a-f]{64}$ ]]
image="oliverqueen18/$service:$build"
if ! grep -Eq '^[[:space:]]*(export[[:space:]]+)?TONTINE_UPLOAD_HOST_PATH[[:space:]]*=' .env; then
    export TONTINE_UPLOAD_HOST_PATH="$PWD/uploads"
fi
compose=(docker compose --env-file .env -f docker-compose.yml)
# Keep the current Compose project, networks, volumes and server environment.
project=$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project"}}' "$service")
[[ -n $project && $project != '<no value>' ]]
compose+=(-p "$project")
previous=$(docker inspect -f '{{.Image}}' "$service")
[[ $previous =~ ^sha256:[0-9a-f]{64}$ ]]
[[ $("${compose[@]}" ps -q "$service") == "$(docker inspect -f '{{.Id}}' "$service")" ]]
docker pull "$image"
[[ $(docker image inspect -f '{{.Id}}' "$image") == "$expected" ]] || {
    echo "L’image téléchargée diffère du build Jenkins." >&2
    exit 1
}

if [[ $service == backend-tontine ]]; then
    : "${TONTINE_DB_PASS:?Mot de passe PostgreSQL absent}" "${TONTINE_JWT_SECRET:?Secret JWT absent}"
    mkdir -p backups
    backup="backups/tontine-$(date -u +%Y%m%dT%H%M%SZ)-$build.dump"
    docker exec postgres-tontine sh -ec 'pg_dump -Fc -U "$POSTGRES_USER" -d "$POSTGRES_DB"' > "$backup.part"
    docker exec -i postgres-tontine pg_restore --list < "$backup.part" >/dev/null
    mv "$backup.part" "$backup"
    echo "Sauvegarde PostgreSQL : $backup"
fi

# A Compose override also works on servers that hard-code :latest.
activate() {
    local ref=$1 id=$2
    printf 'services:\n  %s:\n    image: "%s"\n' "$service" "$ref" |
        "${compose[@]}" -f - up -d --no-deps --pull never --no-build "$service" || return 1
    [[ $(docker inspect -f '{{.Image}}' "$service") == "$id" ]] || return 1
    if [[ $service == backend-tontine ]]; then
        local ready=false
        for attempt in {1..36}; do
            if docker exec backend-tontine wget -q -T 4 -O /dev/null http://127.0.0.1:6000/api/public/content; then
                ready=true
                break
            fi
            sleep 5
        done
        "$ready" || return 1
        # Nginx resolves the backend container name when loading its configuration.
        docker exec frontend-tontine nginx -s reload || return 1
    fi
    for attempt in {1..12}; do
        if docker exec frontend-tontine wget -q -T 4 -O /dev/null http://127.0.0.1/ &&
           docker exec frontend-tontine wget -q -T 4 -O /dev/null http://127.0.0.1/api/public/content; then
            return 0
        fi
        sleep 5
    done
    return 1
}

rollback="tontine-rollback/$service:previous"
docker image tag "$previous" "$rollback"
if ! activate "$image" "$expected"; then
    echo "Échec du déploiement. Rétablissement de l’image précédente." >&2
    activate "$rollback" "$previous" || { echo "Échec du retour arrière. Intervention nécessaire." >&2; exit 2; }
    exit 1
fi
echo "Déploiement vérifié : $image"
