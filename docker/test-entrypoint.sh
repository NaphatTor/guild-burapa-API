#!/bin/sh
set -eu
entrypoint="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)/entrypoint.sh"
scratch="$(mktemp -d)"
mkdir "$scratch/bin"
trap 'rm -f "$scratch/bin/java"; rmdir "$scratch/bin" "$scratch"' EXIT HUP INT TERM
cat > "$scratch/bin/java" <<'FAKE'
#!/bin/sh
printf '%s\n' "$SERVER_PORT" "$@"
FAKE
chmod +x "$scratch/bin/java"
for port in 0 65536 invalid 999999999999999999999; do
  if PORT="$port" PATH="$scratch/bin:$PATH" sh "$entrypoint" >/dev/null 2>&1; then
    echo 'Invalid PORT was accepted' >&2; exit 1
  fi
done
for port in 8084 10000; do
  actual="$(PORT="$port" SERVER_PORT=1234 PATH="$scratch/bin:$PATH" sh "$entrypoint" --spring.profiles.active=local)"
  expected="$(printf '%s\n' "$port" '-jar' '/app/app.jar' '--spring.profiles.active=local')"
  if [ "$actual" != "$expected" ]; then echo 'PORT or argument forwarding failed' >&2; exit 1; fi
done
echo 'Entrypoint: four rejected ports and two valid PORT/argument forwarding cases passed (stub JVM only)'
