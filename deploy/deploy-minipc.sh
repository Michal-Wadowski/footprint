#!/usr/bin/env bash
# Builds the application on redmi-node and (re)deploys it as footprint-service on minipc.
# The compose service, nginx route, welcome card and secrets on minipc are set up once (see README section "Deployment").
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BUILD_DIR=/mnt/minipc/home/michal/docker/footprint-build
SERVICE=footprint-service
HEALTH_URL=http://192.168.0.52:8093/health
APP_URL=http://192.168.0.52/footprint/
HEALTH_ATTEMPTS=60
BUILD_HOST=redmi-node
BUILD_HOST_DIR=builds/footprint
MAVEN_IMAGE=eclipse-temurin:25-jdk
NODE_IMAGE=node:24-alpine

# Built on redmi-node, whose 8 cores beat this machine's spare ones; the jar is arch-independent, so it runs on minipc as is.
# Only the files git knows go there, never ignored ones such as secrets or target/. ~/.m2 there keeps Maven's downloads.
git -C "$PROJECT_DIR" ls-files -co --exclude-standard -z | tar -C "$PROJECT_DIR" --null -T - -czf - \
    | ssh "$BUILD_HOST" "rm -rf $BUILD_HOST_DIR && mkdir -p $BUILD_HOST_DIR .m2 && tar -xzf - -C $BUILD_HOST_DIR"
ssh "$BUILD_HOST" "docker run --rm --user 1000:1000 -e HOME=/build-home -e MAVEN_OPTS=-Duser.home=/build-home \
    -v \$HOME/.m2:/build-home/.m2 -v \$HOME/$BUILD_HOST_DIR:/src -w /src $MAVEN_IMAGE ./mvnw -q package"
ssh "$BUILD_HOST" "docker run --rm --user 1000:1000 -v \$HOME/$BUILD_HOST_DIR:/src -w /src $NODE_IMAGE \
    node --test 'src/test/js/*.test.mjs'" >/dev/null
mkdir -p "$BUILD_DIR"
cp "$PROJECT_DIR/deploy/Dockerfile" "$BUILD_DIR/Dockerfile"
# The phone writes the jar straight into minipc's build dir over its NFS mount
ssh "$BUILD_HOST" "cp $BUILD_HOST_DIR/target/footprint-0.1.jar $BUILD_DIR/footprint.jar"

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
