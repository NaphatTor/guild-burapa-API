# Guild Burapa API

Spring Boot 4.1.2, Java 25 LTS, Maven, Spring Security and Firebase Admin SDK backend. `pom.xml` and `src/` are at this repository root; there is no nested `backend/` folder.

- API repository: https://github.com/NaphatTor/guild-burapa-API
- Frontend: https://github.com/NaphatTor/guild-burapa-UI
- Authoritative plan: [database-api-plan.md in UI](https://github.com/NaphatTor/guild-burapa-UI/blob/main/database-api-plan.md)
- Admin API contract: [ADMIN_API.md](ADMIN_API.md)

## Build and tests

Use Java 25 LTS (verified with Temurin 25.0.5) and Maven 3.9+. Java 24 is rejected by Maven Enforcer. Set JAVA_HOME to your installed JDK 25 directory; the path below is an example. Ordinary tests do not need Firebase credentials or running emulators:

```powershell
$env:JAVA_HOME = 'C:\tools\temurin-25'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GOOGLE_APPLICATION_CREDENTIALS = ''
$env:RUN_FIREBASE_LIVE_SMOKE = 'false'
mvn clean verify
```

For the current repeatable transaction/import/restore Emulator suite and actual counts, see [emulator-transactions.md](docs/emulator-transactions.md). Live credential smoke is intentionally opt-in and must not be enabled without separate authorization for live access. If the global Maven mirror is unreachable, use temporary command-specific `-gs` and `-s` settings pointing to Maven Central, and remove the temporary file afterward. Never modify global settings or put settings/credentials in this repository.

## Local Emulator Suite (owned only by this repository)

Use Node 24.22.1 and Java 25 LTS. From this API repository root, start only:

```powershell
$env:JAVA_HOME = 'C:\tools\temurin-25'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GOOGLE_APPLICATION_CREDENTIALS = ''
npx --yes firebase-tools emulators:start --project burapa-ed6dd --only auth,firestore
```

Check ports before starting. If the existing local suite is already running, reuse it; do not launch another one. This workflow does not start Hosting Emulator. The UI repo owns Hosting configuration and does not start Auth/Firestore emulators.

| Service | Loopback port |
| --- | --- |
| Angular in UI repo | 4201 |
| Spring Boot | 8082 |
| Firestore | 8083 |
| Firebase Auth | 9098 |
| Emulator UI | 4001 |
| Emulator hub / logging / Firestore websocket | 4401 / 4501 / 9151 |

Do not stop or reconfigure processes using 8080 or 4200.

In another terminal at this API root, run:

```powershell
$env:JAVA_HOME = 'C:\tools\temurin-25'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GOOGLE_APPLICATION_CREDENTIALS = ''
$env:FIREBASE_PROJECT_ID = 'burapa-ed6dd'
$env:FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9098'
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8083'
$env:SERVER_PORT = '8082'
$env:CORS_ALLOWED_ORIGINS = 'http://localhost:4201,http://127.0.0.1:4201'
java -jar target/guild-seed-finder-api-0.1.0-SNAPSHOT.jar --spring.profiles.active=local
```

`.env.example` is a reference only; Spring does not load it automatically. Do not copy the original project's credential or environment files. Local mode requires both emulator hosts on loopback and uses no real credential. Live mode requires external ADC and rejects emulator variables; do not run against Firebase production during local work.

Firestore rules deny all direct client access; Angular uses `/api/v1`. The backend validates role, active status and seed ownership. There is no PostgreSQL, JPA or Flyway.

## Acceptance and exclusions

The original local integration passed API/HttpClient checks, ownership/ADMIN access, concurrency conflicts, direct Firestore denial and an isolated Firestore outage. Those historical checks are supplemented by the checked-in [real DAO/SDK transaction suite](docs/emulator-transactions.md), including concurrent seed/flower writes, interrupted provisioning and late-commit readback. Starter-only migration dry-run/apply/rerun is verified with the checked-in importer Emulator test; the owner confirmed starter-only source and no browser export is needed. Two-device/redeploy persistence, backup/restore and rollback remain pending in the UI plan. The UI production API URL is https://guild-burapa-api.onrender.com/api/v1; current production settings are documented in docs/deployment.md. Nothing in this README authorizes deployment.

Do not commit service-account files, private keys, real tokens/passwords, emulator exports, `target/`, dependencies, logs or caches. Emulator state and old development fixtures were deliberately not copied during the repository split.

## Legacy migration

See [migration/README.md](migration/README.md) and its linked UI guide. scripts/migrate.ps1 defaults to offline validation, supports read-only Emulator preflight and requires explicit -Apply for writes. Only loopback Firestore 8083/project burapa-ed6dd is accepted. Keep private exports, mappings and reports under ignored migration-private/. No Auth accounts or ADMIN roles are created by the importer, and no credentials are needed.

## Historical free hosting evaluation (before deployment)

The owner requires no spending, no card and Firebase Hosting Spark; Cloud Run and a Blaze upgrade are excluded. See [the Render Free assessment](docs/free-hosting-assessment.md) for actual Java 24 memory/startup measurements, official provider limits and the pending Docker/container checks. No host is selected or deployed, and no application/production configuration was changed by this assessment.

## Java 25 container preparation

See [container-evaluation.md](docs/container-evaluation.md) for Dockerfile/.dockerignore, non-root runtime, required live CORS, platform PORT and six entrypoint checks. Docker Engine is unavailable locally, so image build, container health and 512 MB / 0.1-CPU measurements remain pending. Native clean verify passed on Temurin 25.0.5; no runtime credential, cloud resource or deployment was created. The linked initial hosting assessment preserves historical Java 24 measurements.

## Experimental deployment (2026-10-28)

Backend is live at https://guild-burapa-api.onrender.com on Render Free / Java 25 LTS. Firebase remains Spark; no billing/card upgrade was performed. See [deployment evidence and operator migration](docs/deployment.md) for runtime configuration, starter import/rerun, first-ADMIN setup and pending browser/acceptance checks. Git pushes do not trigger deploys.

## Backup, restore and rollback

Use [the recovery guide](docs/backup-restore-rollback.md) before live write acceptance. It distinguishes scoped compensating seed saves, tagged operator snapshots, synthetic Emulator restoration and independent Hosting/Render code rollback. Full production restore and release rollback rehearsal remain pending; no production restore command is exposed.


## Transaction release preparation (2026-10-28; not deployed)

See [repeatable Emulator commands and actual evidence](docs/emulator-transactions.md). Java 25 clean verify ran with all local Emulator opt-ins: 103 passed / one live smoke skipped. No transaction runtime bug was found, so this chunk adds regression tests/runner/docs without changing DAO behavior or API contracts. The UI's lost-response handling compares authenticated readback data/version without retrying writes; unchanged data remains unconfirmed because the original request may commit later. Live production smoke, RAM/load and release rollback are not claimed for this un-deployed revision.


For the next release, use [the current release checkpoint](docs/release-checkpoint.md) and the linked UI deploy/rollback checklist. Earlier preparation paragraphs are historical; the latest checkpoint does not deploy or assert current-production smoke/container acceptance.

## Guild performance (2026-10-29; not deployed)

Race scores per round, cumulative donations and the pass threshold, with an Emulator-only sheet importer. See [performance.md](docs/performance.md).

Read-quota protection (in-memory cache and the `inventorySummary/current` document): see [read-cost.md](docs/read-cost.md).
# Google registration

See [docs/google-registration.md](docs/google-registration.md) for the registration/approval API and access rules. Provider enablement and production deployment remain separate steps.
