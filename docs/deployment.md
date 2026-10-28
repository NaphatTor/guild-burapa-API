# Experimental deployment: Firebase Spark and Render Free

Latest un-deployed transaction/recovery release: [release-checkpoint.md](release-checkpoint.md). Local evidence and future deploy authorization are separate from the historical live evidence below.

Operator authorization: 2026-10-28, in the deployment chat. This does not authorize paid plans, card verification, Blaze, Cloud Billing, Cloud Run, unrelated infrastructure, destructive data changes or automatic future deployments.

## Backend deployed

- API: https://guild-burapa-api.onrender.com
- Render service: `srv-dbgju0m7bikc73ad25cg`, Singapore, Free ($0/month, 0.1 CPU / 512 MB).
- First deploy: `dep-dbgju1e7bikc73ad2850`, source `64b10e4add3a4121d8e3f7a1b27fa96031cd4cbc`, succeeded 2026-10-28. The production migration CLI is an operator tool added afterward; it does not change the running HTTP endpoints.
- Runtime observed in Render logs: Java **25.0.4.1**, Spring Boot 4.1.2, `live` profile, port 10000. Local tests use Temurin 25.0.5; these are different patch levels within Java 25 LTS.
- Builder resolved `maven:3.10.0-eclipse-temurin-25-noble@sha256:5f169ad0fa2e24640011e9670a2c6e0d62f74f1308675bdaa1a76b6475581959`; runtime resolved `eclipse-temurin:25-jre-noble@sha256:ce8543ddd3070ccbeaac2106a74c9387ddeb8d47a1c43348345715c1ef245c7f`.
- Docker build runs `clean verify` without live/Emulator opt-in tests. No local Docker Engine repair was attempted.
- Initial application start: 78.2 seconds, JVM process running for 90.697 seconds; entire initial deploy about three minutes. This is an initial provider/container start, not an idle-wake distribution or a memory/load benchmark.

Runtime settings (non-secret values only):

```text
SPRING_PROFILES_ACTIVE=live
FIREBASE_PROJECT_ID=burapa-ed6dd
GOOGLE_APPLICATION_CREDENTIALS=/etc/secrets/firebase-service-account.json
CORS_ALLOWED_ORIGINS=https://burapa-ed6dd.web.app,https://burapa-ed6dd.firebaseapp.com
```

Docker binds `0.0.0.0` and honors Render `PORT`. Keep emulator variables absent. Store credential contents only in the Render runtime secret file. Its name/path are public configuration, its contents are not. `.dockerignore` is an allowlist; explicit COPY statements exclude the secret even though Render can place secret files in the build context. Do not inspect full browser accessibility snapshots of credential forms: even saved secret-file controls can expose contents. Use only targeted metadata controls and runtime readiness to verify credentials.

Auto-deploy is Off: a Git push is not deployment approval. A future authorized deploy may use Manual Deploy after build/tests and secret review. No paid resources, disks, jobs or add-ons were selected. Stop if the provider asks for a card or payment. Free instances sleep after inactivity; no keep-alive workaround is configured. See [Render Free](https://render.com/docs/free) and [Spark](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans).

## Firebase and verified probes

Project `burapa-ed6dd` remains Spark ($0/month). Created Standard Firestore `(default)` in `asia-southeast1`, production-mode rules deny all direct client read/write; scheduled paid backups remain disabled. Enabled only Email/Password authentication, without upgrading to Identity Platform. No application data was written before the reviewed import.

Observed externally: health 200, missing Bearer 401, Hosting-origin CORS preflight 200 with its exact origin, unrelated origin 403 with no allow-origin. Initial readiness returned 503 under its five-second connection budget; the subsequent warm read returned 200 in about 324 ms. Do not mistake process health for database readiness. Confirm both before acceptance.

## Explicit production starter migration

The old `scripts/migrate.ps1` and `MigrationStore.connect` remain Emulator-only, fixed to loopback port 8083. Do not weaken them. The new `scripts/migrate-production.ps1` uses a separate CLI, requires explicit project/database/source SHA-256/private report, and defaults to a read-only live dry-run. It accepts only the confirmed starter counts (13 members, 65 flowers, 79 seed links), without warnings, duplicates or inferred remapping. It uses the same deterministic member/flower mapping as Emulator import.

Use Java 25 and an external ADC file. Keep exports, mappings, reports and backups **outside every Git checkout**, inside a `migration-private` directory. The CLI rejects existing output files, outputs inside a Git checkout, source hash changes, wrong targets, any emulator variables and target identity conflicts. It never creates Auth users, deletes documents or overwrites member/flower metadata.

Example operator commands; use unique output names and review dry-run before apply:

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = 'D:\private\firebase-service-account.json'
Remove-Item Env:FIRESTORE_EMULATOR_HOST -ErrorAction SilentlyContinue
Remove-Item Env:FIREBASE_AUTH_EMULATOR_HOST -ErrorAction SilentlyContinue
$source = 'D:\private\migration-private\starter-source.json'
$hash = (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash
./scripts/migrate-production.ps1 -Project burapa-ed6dd -Database '(default)' -InputFile $source -SourceSha256 $hash -Report 'D:\private\migration-private\dry-run-unique.json'
./scripts/migrate-production.ps1 -Project burapa-ed6dd -Database '(default)' -InputFile $source -SourceSha256 $hash -Apply -Report 'D:\private\migration-private\apply-unique.json' -Backup 'D:\private\migration-private\before-apply-unique.json'
```

Before writing, inspect existing Firebase Auth accounts separately with authorized SDK tools (never export passwords/hashes). The apply command snapshots all Firestore documents/subcollections, including existing profiles, before its first write. Snapshots preserve timestamp nanoseconds and tagged Firestore values. The snapshot is a bounded operator backup, not a managed/PITR backup or tested restoration system. Pause writers during migration. A failure can leave additive partial progress: inspect before deciding to rerun, never blindly loop or delete collections.

2026-10-28 evidence: source copied outside Git and SHA-256 verified; production dry-run proposed 13/65/79 with zero user profiles and no conflicts; Auth inspection initially found zero accounts. Apply created 13 members, 65 flowers and 79 links. Repeat apply created/updated zero, unchanged 13/65/79. Private snapshots/reports remain under the operator's LocalAppData GuildBurapa migration-private folder, outside the repos. No browser localStorage was read or changed.

## First ADMIN and pending acceptance

The owner chose username `admin` and entered the password directly into Firebase Console; no password was read by tooling. After verifying the exact enabled Auth account, an operator authenticated with ADC created `users/{verifiedUid}` and `usernames/admin` in one atomic commit with `exists=false` preconditions. Both were absent before creation, and both were read back to verify matching UID, ADMIN role, active profile and ACTIVE reservation. The profile has null memberId and provisioning=false. No public bootstrap endpoint exists and no existing profile was overwritten.

Future first-ADMIN recovery must inspect existing Auth/profile/reservation state first. Do not rerun bootstrap against conflicting identities or silently elevate an account. MEMBER accounts must be explicitly assigned reviewed member IDs; do not infer ownership from game names.

Browser follow-up on 2026-10-28 verified Hosting publication, ADMIN login/session restoration/logout, protected seed save/read-back, Overview/search and Admin read access. The one seed temporarily removed by the paused smoke was restored using an atomic create-only write and member update-time precondition, preserving other data and keeping a backup outside Git. Source flags remain 3 active / 10 inactive members. Signed-out /admin redirects to login. No account/reset-password mutation form was submitted. See the [UI browser evidence](https://github.com/NaphatTor/guild-burapa-UI/blob/main/firebase/deployment.md).

A long-idle browser session exhausted its finite cold-start retry budget with a backend/network message, retained Firebase identity, and reconnected on manual retry. Navigation limitation: after retry on access-denied, the existing return-to-inventory link must be clicked. Health/readiness then returned 200/200. Quantitative/repeated idle-wake measurements remain pending.

Pending: live MEMBER checks when a real MEMBER account exists, sustained 512 MB RAM/load measurement, two-device conflict/persistence, redeploy persistence, restoration and rollback rehearsal. Record only checks actually performed; these pending items do not become complete because build/tests pass. The owner must revoke the previously exposed Firebase CLI OAuth grant if that step is not already complete; fresh login does not prove revocation. No credential, token, source export or private backup is committed.


## Recovery and MEMBER acceptance follow-up (2026-10-28)

See [backup, restore and rollback](backup-restore-rollback.md) for the exact two-repository recovery procedure and synthetic Emulator rehearsal. A read-only production profile inspection found one ADMIN and no MEMBER profile; live MEMBER acceptance is blocked pending the owner-selected username/member mapping and owner-entered password. No production account or seed was changed during that inspection. UI login-route cold-start recovery has since passed on the published retry-navigation build; access-denied-route live recovery remains a separate scenario.


## Live MEMBER acceptance completed (2026-10-28)

The owner explicitly approved an isolated synthetic member and temporary `member.test` MEMBER account, a securely generated random password, and exact-ID deletion after testing. Neither was bound to a real member. Existing ADMIN endpoints created the resources; an external, owner/SYSTEM-only SDK harness kept the immutable current baseline, created IDs and private reports outside Git. Passwords were used only in memory and a temporary protected local file; no credential or token is in this report. No IAM role was added and no delete endpoint was introduced.

Passed against the deployed HTTPS application/API:

- Password login, browser session reload, logout, signed-out guard and second login.
- MEMBER selector locked to its own synthetic member; self seed save via direct API and real UI, GET/readback and browser reload.
- Both save exercises restored the synthetic member's original empty seed set and reloaded it before cleanup; normal seedVersion advanced rather than being rewound.
- A valid PUT targeting another active member returned 403 ACCESS_DENIED; its set/version stayed unchanged. All five Admin mutation routes returned 403 for MEMBER before validation (empty bodies avoided side effects if a gate regressed).
- /admin redirected the authenticated MEMBER to access-denied and no Admin menu/content was available. Overview/search loaded the active-owner view; debounce reduced search to one existing flower and expansion displayed its two active owners.
- After 978 seconds without operator Backend requests, Render logs showed graceful shutdown and a new process. Reloading MEMBER kept Firebase identity and displayed connecting, then a safe network/backend error at the sampled 101-second observation. One explicit retry from access-denied returned automatically to inventory without password reentry or another link click, confirmed at the sampled 141-second observation. These observations are not precise latency benchmarks or a provider SLA; this remains a slow Free cold start.

Cleanup passed using the approved exact-ID SDK procedure: disabled/revoked/deleted only the newly created Auth UID, atomically deleted its matching profile/reservation/synthetic member after update-time checks, and verified no seed/orphan documents remained. Auth UID set returned to baseline. All 160 pre-existing Firestore documents retained identical fields **and update times**. The current baseline had 13 members, 65 flowers and 80 seed links; do not replace it with the older imported starter's 79 links. All temporary test data and the local password file are gone. Private backups/IDs/reports remain outside Git.

Rechecked Firebase Spark and Render Free ($0, 0.1 CPU / 512 MB). No code/runtime change, production restore, release rollback, billing change or new deployment was necessary. Post-acceptance validation reran successfully: UI 71/71 with production build, and Java 25 clean verify 69 passed / one live smoke skipped with synthetic Emulator restore/import opt-ins. Live checks above supplement that evidence; they are not a new Maven live-credential smoke run. Sustained RAM/load, two-device conflict, post-deploy persistence, full-production restore and actual release rollback remain pending. Earlier pending MEMBER/access-denied notes are historical and are superseded by this section.
