#!/bin/sh
set -eu

port="${PORT:-10000}"
case "$port" in
  ''|*[!0-9]*) echo 'PORT must be numeric' >&2; exit 1 ;;
esac
if [ "${#port}" -gt 5 ] || [ "$port" -lt 1 ] || [ "$port" -gt 65535 ]; then
  echo 'PORT must be between 1 and 65535' >&2
  exit 1
fi
export SERVER_PORT="$port"

# Hosts without secret-file support (e.g. Hostless) pass the service account
# as base64 in FIREBASE_SERVICE_ACCOUNT_B64. Write it to a private runtime file
# and point ADC at it; the env var is removed before the JVM starts.
if [ -n "${FIREBASE_SERVICE_ACCOUNT_B64:-}" ]; then
  if [ -n "${GOOGLE_APPLICATION_CREDENTIALS:-}" ]; then
    echo 'Set only one of FIREBASE_SERVICE_ACCOUNT_B64 or GOOGLE_APPLICATION_CREDENTIALS' >&2
    exit 1
  fi
  cred_dir="$(mktemp -d)"
  chmod 700 "$cred_dir"
  cred_file="$cred_dir/firebase-service-account.json"
  ( umask 077; printf '%s' "$FIREBASE_SERVICE_ACCOUNT_B64" | base64 -d > "$cred_file" ) || {
    echo 'FIREBASE_SERVICE_ACCOUNT_B64 is not valid base64' >&2
    exit 1
  }
  unset FIREBASE_SERVICE_ACCOUNT_B64
  export GOOGLE_APPLICATION_CREDENTIALS="$cred_file"
fi
exec java -jar /app/app.jar "$@"
