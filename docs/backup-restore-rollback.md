# Backup, restore and release rollback

Applies to the two existing repositories: UI owns Angular/Hosting; API owns Maven, Firestore rules/indexes and the only Auth/Firestore Emulator configuration. Production is Firebase `burapa-ed6dd`, Firestore `(default)` in `asia-southeast1`, Hosting Spark and Render Free. Do not enable billing, managed paid backups, PITR, storage buckets or another cloud project to follow this guide.

## Before a live MEMBER write test

1. Confirm the owner-selected username, exact Firebase UID and `users/{uid}.memberId`; verify the member exists and is active. Never infer ownership from a nickname. Inspect enabled Auth metadata without password hashes. Password entry/creation belongs to the owner in the normal HTTPS form, never chat, terminal arguments or Git.
2. Read the target member and the **complete** `members/{memberId}/seeds` subcollection, including metadata and exact Firestore values. Save a new snapshot plus UTC capture time/project/database/document paths outside every Git checkout, under a private `migration-private` directory. Restrict its Windows ACL; keep a second byte-identical backup, compare SHA-256 and read back both before any mutation. Do not print fields or upload a backup to a ticket. A seed-only snapshot is scoped test evidence, not a full database backup.
3. Also snapshot the other member used by the forbidden-write check. Record expectedVersion and updateTime privately. Read the current state immediately before testing; stop on any intervening writer. Prefer a single reversible change to an existing seed, no new flower/account/member beyond the explicitly approved account.
4. Use the MEMBER's real Bearer identity for direct API checks, never an ADMIN token or ADC database access as proof of MEMBER authorization. A token may be used in memory by an authorized SDK harness; never print it, save it in a script, shell history, report or browser storage export.
5. Reject writes to the other member with 403; verify both their seed set and version stayed unchanged. Reject /admin in the browser and each protected Admin API route with 403. Do not treat client hiding/disabled controls as server authorization evidence.
6. In a finally/cleanup path, restore the original **seed set** through the normal authorized seed API, with the latest reviewed expectedVersion. Verify the success response, GET the saved set, then reload the browser and compare the exact original flower IDs. Do not roll seedVersion backwards: valid test save/compensating save may advance it and timestamps; record the changes privately. On 409 or unexpected state, stop instead of overwriting a concurrent writer. Keep the backup and report until cleanup is confirmed. Do not mark the test complete with an outstanding changed seed.

Do not hard-delete or replace whole production collections, replay the starter importer to undo a test, or blindly restore a whole member document. No production restoration is authorized by this guide. The test account remains subject to the owner's retention decision; do not delete it automatically.

## Existing backup formats and limits

`scripts/migrate-production.ps1` / `ProductionMigrationCli` snapshots all discovered Firestore documents before its approved starter import. Its envelope is `project`, `database`, `capturedAt`, `documents: [{path, fields}]`. Nulls are retained; SDK Timestamp values use `$firestoreType: timestamp` plus seconds/nanos, and references/geopoints/blobs have explicit tags. Keep nanoseconds and integer types; ordinary JSON.stringify of SDK objects is not a compatible backup. Reserve the `$firestoreType` field for those tags; review arbitrary maps with that field before recovery.

The snapshot is bounded to 5,000 documents and unsupported types fail before import. It is a sequential operator snapshot: quiesce writers for consistency. It is not a managed consistent point-in-time backup, native Emulator export, Auth backup, password export or ready-to-run restore command. The additive importer does not restore removed seeds and must never be described as rollback.

## Emulator-only restore rehearsal

Run from API root with Java 25 LTS. Inspect ports 8083, 9098, 4001, 4401, 4501 and 9151 first; reuse an existing suite or stop if occupied by unrelated work. Never touch 8080/4200. Clear live credentials before starting the local suite:

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = ''
$env:RUN_FIREBASE_LIVE_SMOKE = 'false'
npx --yes firebase-tools emulators:start --only firestore,auth --project burapa-ed6dd
```

In another API terminal using Java 25:

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = ''
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8083'
$env:FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9098'
$env:RUN_BACKUP_RESTORE_EMULATOR_TEST = 'true'
$env:RUN_MIGRATION_EMULATOR_TEST = 'true'
$env:RUN_FIREBASE_LIVE_SMOKE = 'false'
mvn clean verify
```

If the global Maven mirror is inaccessible, supply external temporary Central settings with `-gs` and `-s`; do not change global settings or commit the temporary file. Host validation in `MigrationStore.connect` accepts only loopback 8083 before any SDK client is created.

`BackupRestoreEmulatorTest` uses only uniquely named synthetic fixtures. It captures the existing tagged snapshot format, changes a fixture and removes one fixture seed, restores those exact paths in a transaction, verifies all fields including timestamp nanoseconds/nulls/reference/blob/geopoint, repeats recovery with zero writes, and proves a stale updateTime precondition cannot overwrite a concurrent writer. An unrelated fixture must retain both fields and updateTime. It finishes with the original fixture seed set restored. This is a test-only reviewed decoder, not a production restore utility. No production snapshot, private user data or passwords are copied to Emulator. The separate migration test covers additive import/rerun; it does not establish restore behavior.

For a future recovery of real data: validate/hash the private snapshot offline, review every path/type and an explicit destination, rehearse with isolated Emulator data and quiesced writers, inspect a dry-run diff, and obtain separate authorization before production apply. A full database/Auth disaster recovery tool is still pending. Native Emulator export/import uses a different format; keep its directory outside Git and never feed it to production. See [Firebase Emulator lifecycle](https://firebase.google.com/docs/emulator-suite/install_and_configure).

## Code rollback, independent of data recovery

- **Hosting:** use the existing site's Firebase Console release history for `burapa-ed6dd` and choose a verified prior release/version. Record the release ID/time and the source commit; retain its assets. Confirm this is the live Spark site before rollback, then check HTTPS bundle identity, SPA routes, login and CORS. Hosting rollback restores files/config, not Firestore/Auth or Backend. See [Firebase Hosting releases](https://firebase.google.com/docs/hosting/manage-hosting-resources).
- **Backend:** existing Render service `srv-dbgju0m7bikc73ad25cg`, Free, auto-deploy Off. Its known successful baseline is deploy `dep-dbgju1e7bikc73ad2850`, source `64b10e4add3a4121d8e3f7a1b27fa96031cd4cbc`. For a later failed release, select that retained successful deploy in Deploys and review rollback configuration before confirmation. Availability depends on retained build artifacts. Render can reuse target environment settings; review live profile, credentials path, exact CORS and absence of Emulator variables without displaying secrets. Recheck Free before any action. If no prior artifact remains, build a reviewed old commit on the same Free service only after approval; do not force-push/rewrite main. See [Render rollbacks](https://render.com/docs/rollbacks).
- **Rules:** rules/indexes are in API root. Keep deny-all client rules; use a reviewed Git revision and explicit project for any separately authorized rules rollback. UI Hosting-only deployments do not publish these files. Never open public access to fix authentication.
- Record before/after release IDs, commits, non-secret config, health/readiness, authorization and readback checks. Code rollback does not repair already-written data. No production rollback or full-production restore rehearsal has been performed by this guide.

## Rehearsal evidence (2026-10-28)

Java 25.0.5 / Maven 3.9.12 `clean verify` passed with both Emulator opt-ins: 70 tests discovered, 69 passed, one live-credential smoke skipped, zero failures/errors. The latest restore source was compiled before this successful run. Synthetic restore/readback/rerun, preservation of an unrelated document and stale-precondition rejection passed against the local Firestore Emulator. No production backup or data was restored; no deployment/rollback was performed.


## Removing an explicitly approved temporary acceptance identity

This is an operator cleanup procedure, never a public delete endpoint or a general account-delete feature. Obtain explicit approval covering the synthetic Auth user, user profile, username reservation, member and its seeds before creation. Keep a private manifest outside Git with the exact server-issued UID/memberId, canonical username, unique creation marker and pre-existing document/Auth ID sets. Record IDs immediately after each successful creation; a timeout requires inspection before any retry.

Use the existing ADMIN create APIs, a cryptographically random password within the current 6–20-character contract, and a private local SDK harness. Keep the password only in memory and a temporary owner/SYSTEM-only file if browser login needs it; never place it in arguments, console output, screenshots, source or reports. Do not add IAM roles merely to sign a test token: an authorized Firebase Admin SDK may consume the already-provisioned external certificate file directly without printing it. Use the MEMBER's password-authenticated token for authorization checks.

Before cleanup, log out the test browser and verify the original synthetic seed set by API and browser reload. Read every manifest target again and require the exact UID/username/member relationship, synthetic creation marker, expected role and creation after the recorded start. Reject any target present in the baseline and any unexpected subcollection. Confirm the seed subcollection is empty after compensating saves; do not assume a parent delete removes children. [Firestore document deletion does not cascade](https://firebase.google.com/docs/firestore/manage-data/delete-data).

Disable only that Auth UID and revoke its refresh tokens, then delete only the manifest's three Firestore documents in a transaction guarded by their reviewed update times. Delete that exact Auth UID with the trusted SDK. If concurrent changes or unknown children appear, stop and review instead of sweeping a collection. If a step fails, retain the manifest and record the partial stage privately; inspect remaining exact targets before resuming. Auth and Firestore are separate systems, so cleanup is not a cross-system atomic operation. No production role or real member may be reused or deleted by this procedure. [Firebase Admin SDK deletion is UID-specific](https://firebase.google.com/docs/auth/admin/manage-users).

Finally, verify Auth user-not-found, absence of the profile/reservation/member and no orphan seed documents. Compare all pre-existing Firestore fields **and update times** against the immutable pre-test snapshot, and verify the original Auth UID set. Remove the local temporary password file and keep only private audit/backup evidence as needed. Never report cleanup complete without these readbacks. A successful temporary-account cleanup does not prove full-database disaster recovery or release rollback.

Render Free currently limits rollback artifacts to the two most recent previous deploys; inspect availability rather than assuming an old release remains recoverable. See [Render Free](https://render.com/docs/free). No paid service is required or authorized for this procedure.


Temporary production identity rehearsal completed 2026-10-28 after explicit owner approval. Direct API and browser self-save exercises restored the original synthetic seed set before cleanup. Exact-ID cleanup and absence checks passed, the original Auth UID set was restored, and all 160 pre-existing Firestore documents retained identical fields/update times. The protected temporary password file was removed. IDs, backup contents and private reports are intentionally excluded from Git. This is scoped cleanup plus compensating saves, not a full-production restore or release rollback rehearsal; those remain pending.

Post-MEMBER acceptance validation reran `mvn clean verify` with Java 25.0.5 and both Emulator opt-ins: 69 passed, one live smoke skipped, BUILD SUCCESS. The locally started suite was stopped afterward; no production restore was executed.
