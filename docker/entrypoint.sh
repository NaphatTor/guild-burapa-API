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
exec java -jar /app/app.jar "$@"
