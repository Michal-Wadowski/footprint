#!/usr/bin/env bash
# Builds the application and (re)deploys it as footprint-service on minipc.
# The compose service, nginx route, welcome card and secrets on minipc are set up once (see README section "Deployment").
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BUILD_DIR=/mnt/minipc/home/michal/docker/footprint-build
SERVICE=footprint-service
HEALTH_URL=http://192.168.0.52:8093/health
APP_URL=http://192.168.0.52/footprint/
HEALTH_ATTEMPTS=60

cd "$PROJECT_DIR"
./mvnw -q package
node --test "src/test/js/*.test.mjs" >/dev/null
mkdir -p "$BUILD_DIR"
cp deploy/Dockerfile "$BUILD_DIR/Dockerfile"
cp target/footprint-0.1.jar "$BUILD_DIR/footprint.jar"

# Only this service: a bare "docker compose up" would also start services that are kept down on purpose
ssh minipc "cd ~/docker && docker compose up -d --build $SERVICE"
# A recreated container may get a new address, which nginx caches; reload only after the config test passes
ssh minipc 'docker exec docker-nginx-1 nginx -t && docker exec docker-nginx-1 nginx -s reload'

for attempt in $(seq "$HEALTH_ATTEMPTS"); do
    if curl -fsS "$HEALTH_URL" >/dev/null 2>&1; then
        echo "Healthy: $APP_URL"
        exit 0
    fi
    sleep 2
done
echo "Not healthy after deploy, see: ssh minipc 'cd ~/docker && docker compose logs --tail 100 $SERVICE'" >&2
exit 1
