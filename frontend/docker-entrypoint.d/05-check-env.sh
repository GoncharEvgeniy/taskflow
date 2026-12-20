#!/bin/sh
# Without this, nginx fails later with an unclear error about its configuration.
if [ -z "${BACKEND_URL:-}" ]; then
  echo "BACKEND_URL must be set, for example http://backend:8080" >&2
  exit 1
fi
