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
# as base64, either whole in FIREBASE_SERVICE_ACCOUNT_B64 or split across
# FIREBASE_SERVICE_ACCOUNT_B64_1 .. _9 (for hosts that cap variable length).
# Whitespace/quotes picked up while pasting are stripped. The value is written
# to a private runtime file for ADC and the variables are removed before the
# JVM starts. Only lengths are logged, never the value.
b64="${FIREBASE_SERVICE_ACCOUNT_B64:-}"
unset FIREBASE_SERVICE_ACCOUNT_B64
parts=0
i=1
while [ "$i" -le 9 ]; do
  eval "part=\${FIREBASE_SERVICE_ACCOUNT_B64_$i:-}"
  if [ -n "$part" ]; then
    echo "FIREBASE_SERVICE_ACCOUNT_B64_$i length: ${#part}" >&2
    b64="$b64$part"
    parts=$((parts + 1))
  fi
  unset "FIREBASE_SERVICE_ACCOUNT_B64_$i"
  i=$((i + 1))
done
unset part

if [ -n "$b64" ]; then
  if [ -n "${GOOGLE_APPLICATION_CREDENTIALS:-}" ]; then
    echo 'Set either the FIREBASE_SERVICE_ACCOUNT_B64 variables or GOOGLE_APPLICATION_CREDENTIALS, not both' >&2
    exit 1
  fi
  b64="$(printf '%s' "$b64" | tr -d ' \t\r\n"')"
  echo "Service account base64 total length: ${#b64} (from $parts split part(s))" >&2
  cred_dir="$(mktemp -d)"
  chmod 700 "$cred_dir"
  cred_file="$cred_dir/firebase-service-account.json"
  ( umask 077; printf '%s' "$b64" | base64 -d > "$cred_file" ) || {
    echo 'Service account value is not valid base64 (check that every part was pasted completely)' >&2
    exit 1
  }
  unset b64
  export GOOGLE_APPLICATION_CREDENTIALS="$cred_file"
fi
exec java -jar /app/app.jar "$@"
