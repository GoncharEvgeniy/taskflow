#!/bin/sh
# Builds the image and checks how it handles the address of the login server (AC-004-01, AC-004-26).
# Needs Docker. Run it in this folder: sh image.test.sh
set -eu

containers=
trap 'for c in $containers; do docker rm -f "$c" > /dev/null; done' EXIT

fail() {
  echo "FAILED: $1" >&2
  exit 1
}

# nginx does not need the backend for these checks, only an address that it can resolve.
backend=BACKEND_URL=http://127.0.0.1:1
authority=http://login.test/realms/taskflow
image=$(docker build -q .)

container=$(docker run -d -e "$backend" "$image")
containers="$containers $container"
status=$(timeout 20 docker wait "$container") || fail "the container keeps running without OIDC_AUTHORITY"
[ "$status" != 0 ] || fail "the container stops without an error if OIDC_AUTHORITY is missing"
docker logs "$container" 2>&1 | grep -q "OIDC_AUTHORITY must be set" || fail "no message names OIDC_AUTHORITY"
echo "ok: the container stops with a message if OIDC_AUTHORITY is missing"

container=$(docker run -d -p 127.0.0.1::8080 -e "$backend" -e "OIDC_AUTHORITY=$authority" "$image")
containers="$containers $container"
url=http://$(docker port "$container" 8080)/config.json
response=$(curl -sSi --retry 10 --retry-all-errors --retry-delay 1 "$url" | tr -d '\r')
expect() {
  echo "$response" | grep -qix "$1" || fail "no line \"$1\" in the answer: $response"
}
expect "HTTP/1.1 200 OK"
expect "Content-Type: application/json"
expect "Cache-Control: no-cache"
expect "{\"authority\":\"$authority\"}"
echo "ok: /config.json has the address from OIDC_AUTHORITY"
