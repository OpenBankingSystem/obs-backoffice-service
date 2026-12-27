#!/usr/bin/env bash
set -euo pipefail
backoffice_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ "$(uname -s)" == "Darwin" ]]; then
  export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE="${TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE:-/var/run/docker.sock}"
  if [[ -z "${DOCKER_HOST:-}" ]]; then
    export DOCKER_HOST="$(docker context inspect --format '{{.Endpoints.docker.Host}}')"
  fi
fi
"$backoffice_root/scripts/check-contracts.sh"
mvn -B -ntp -f "$backoffice_root/../obs-tls/pom.xml" install -DskipTests
mvn -B -ntp -f "$backoffice_root/../obs-messaging-contract/pom.xml" install -DskipTests
mvn -B -ntp -f "$backoffice_root/../obs-messaging/pom.xml" install -DskipTests
mvn -B -ntp -f "$backoffice_root/../obs-audit-service/pom.xml" -pl api -am install -DskipTests
mvn -B -ntp -f "$backoffice_root/../obs-backoffice-auth/pom.xml" verify
mvn -B -ntp -f "$backoffice_root/pom.xml" -Dbackoffice.auth.jar="$backoffice_root/../obs-backoffice-auth/target/obs-backoffice-auth-0.1.0-SNAPSHOT.jar" verify
