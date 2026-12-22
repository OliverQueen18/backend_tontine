#!/usr/bin/env bash
set +x
set -euo pipefail
: "${VPS_KEY:?}" "${VPS_USER:?}" "${APP_NAME:?}" "${DOCKER_TAG:?}"
expected=$(docker image inspect -f '{{.Id}}' "$DOCKER_IMAGE:$DOCKER_TAG")
{
    printf 'service=%q\nbuild=%q\nexpected=%q\n' "$APP_NAME" "$DOCKER_TAG" "$expected"
    if [[ $APP_NAME == backend-tontine ]]; then
        printf 'export TONTINE_DB_PASS=%q\nexport TONTINE_JWT_SECRET=%q\n' \
            "${TONTINE_DB_PASS:?}" "${TONTINE_JWT_SECRET:?}"
    fi
    cat ci/deploy-vps.sh
} | ssh -T -o BatchMode=yes -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes \
    -o ConnectTimeout=15 -o ServerAliveInterval=20 -i "$VPS_KEY" \
    "$VPS_USER@tontine-marche.com" 'bash -se'
