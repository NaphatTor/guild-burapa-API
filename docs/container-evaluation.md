# Java 25 container preparation for Render Free evaluation

Historical preparation scope (2026-10-27): prepare and test source locally. No cloud resource, card, Blaze upgrade, deployment, ADMIN bootstrap or production import is authorized. Frontend remains Firebase Hosting Spark; Spring Boot, Firebase Auth and Firestore architecture are unchanged.

## Build and runtime

`pom.xml` targets Java **25 LTS**, enforced as `[25,26)`. `.java-version` selects major 25 so security patches can advance within the LTS stream. Local verification used portable Temurin **25.0.5+8**, downloaded from the official Adoptium API with a SHA-256 check, and Maven 3.9.12. The toolchain archive is ignored and is not part of the repository.

The multi-stage Dockerfile uses the official `maven:3.10.0-eclipse-temurin-25-noble` builder and `eclipse-temurin:25-jre-noble` runtime. The builder runs `clean verify` with both Firebase opt-in tests disabled. The runtime contains only the JAR and entrypoint, runs as UID 10001 / GID 1000, and leaves room for native memory with a 256 MiB heap. GID 1000 is compatible with Render runtime secret-file access. The memory flags are an evaluation starting point, not proof of compliance with a 512 MB cgroup limit.

`.dockerignore` allows only the build sources, pom and entrypoint; it excludes credentials, exports, emulator data, Git, dependencies, caches and existing build output. Dockerfile COPY instructions do not copy the whole context. `.gitattributes` preserves LF shell scripts. No credential is a build argument, image layer or committed file.

When a local Docker Engine is available, build only a local image:

```powershell
docker build --pull -t guild-burapa-api:java25 .
```

Check the built image's `java -version` and patch level, retain the resolved digest in evaluation evidence, and rebuild with `--pull` for security updates. The mutable Java-25 tag tracks that major; the actual image patch/digest has not been verified here because the Engine is unavailable. See the official [Maven image catalog](https://github.com/docker-library/official-images/blob/master/library/maven) and [Temurin image catalog](https://github.com/docker-library/official-images/blob/master/library/eclipse-temurin).

## Runtime settings to review before any future deployment

- Docker defaults to the `live` profile; missing credentials do not fall back to emulators. `live` rejects Auth/Firestore Emulator variables as before.
- `application-live.yml` listens on `0.0.0.0`, uses `PORT`, then `SERVER_PORT`, then 10000. The entrypoint validates PORT in 1–65535 and forwards it as SERVER_PORT. The local profile and its ports remain unchanged.
- `CORS_ALLOWED_ORIGINS` is required in `live`; use exact verified HTTPS Hosting origins, never `*`. Firebase project remains `burapa-ed6dd`.
- Future Render runtime credentials require a separately reviewed runtime-only secret file at `/etc/secrets/<filename>` and its external GOOGLE_APPLICATION_CREDENTIALS path. Do not upload or create one for this evaluation. Keep secret files out of image builds; Render can put them in the build context. See [Render secret-file guidance](https://render.com/docs/docker-secrets).
- Health paths remain `/api/v1/health` and `/api/v1/health/ready`. Probe frequency must be bounded because readiness reads Firestore. The later authorized deployment set the UI production API URL to https://guild-burapa-api.onrender.com/api/v1; see deployment.md. This historical preparation note is not a current placeholder blocker.

## Evidence and limitations

- Temurin 25.0.5 `mvn clean verify`: 62 tests, 61 pass, one live-credential smoke skipped; the migration Emulator test was enabled against the existing loopback suite. Three deployment-profile tests resolve real YAML without loading Firebase credentials.
- The packaged Java 25 JAR also passed a native local smoke at port 8084: health 200 after 4.518 seconds, Firestore Emulator readiness 200, missing Bearer 401 and allowed CORS preflight. This single Windows process start is not a constrained-container or provider wake-up measurement.
- `docker/test-entrypoint.sh`: four invalid-port and two PORT/argument-forwarding cases use a stub JVM; they do not start a container or contact Firebase.
- Docker CLI is installed but the Linux Engine pipe is absent. It was checked once for this change; no machine/WSL repair or repeated start attempts were performed. **Docker build, container health, image permissions and 512 MB / 0.1-CPU RAM/cold-start measurements remain pending.**
- The earlier [hosting assessment](free-hosting-assessment.md) contains historical Java 24 Windows measurements only. They are not Java 25 container evidence.

The Angular cold-start policy now allows only GET/HEAD to retry transient network/timeout/502/503/504 failures, at most twice after the initial attempt. Each attempt allows 30 seconds, with delays of 1 then 2 seconds (about 93 seconds for a stalled backend request). Writes retain a 10-second timeout and never retry automatically. Login/profile screens preserve signed-in identity and offer manual retry without treating network failures as invalid credentials. See the UI repository's updated Firebase guide and tests.

Before selecting Render Free, still measure real constrained-container memory/startup and sustained load, then accept the provider wake-up behavior under a separately authorized free-service evaluation. No hosting decision or production readiness is implied by preparing this Dockerfile.

## Later authorized deployment (2026-10-28)

The owner subsequently authorized Render Free deployment with no card/billing. The actual image build and initial live start passed on Render; see [deployment.md](deployment.md) for Java patch/digests, startup duration, credential verification and remaining RAM/idle-wake/acceptance limits. Local Docker remains unavailable. Earlier no-deploy statements describe the preparation phase, not the later authorization.
