#!/bin/sh
# Without this, nginx fails later with an unclear error about its configuration.
if [ -z "${BACKEND_URL:-}" ]; then
  echo "BACKEND_URL must be set, for example http://backend:8080" >&2
  exit 1
fi
if [ -z "${OIDC_AUTHORITY:-}" ]; then
  echo "OIDC_AUTHORITY must be set, for example http://localhost:8180/realms/taskflow" >&2
  exit 1
fi
# nginx puts any path in BACKEND_URL, even a single "/", in place of /api/, and the backend would not find the request.
case "${BACKEND_URL#*://}" in
  */*)
    echo "BACKEND_URL must have no path or trailing slash, for example http://backend:8080" >&2
    exit 1
    ;;
esac
