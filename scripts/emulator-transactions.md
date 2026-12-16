# Real transaction regression suite

This suite uses the installed Firebase Admin 9.11.0 SDK, Firestore DAO transactions and Auth Emulator. Transactions/futures are not mocked. Controller tests use standalone MockMvc with the real service/DAO and JSON error advice; they do not replace the separate Bearer/role security tests or claim browser/network end-to-end coverage.

Prerequisites: Node 24.22.1, Java 25 LTS in JAVA_HOME, Maven 3.9+, installed Firebase CLI (or npx firebase-tools), cached/downloadable Firestore Emulator. No Firebase login or production credential is required. Remove GOOGLE_APPLICATION_CREDENTIALS **from this test shell only**; do not delete credential files. Use a fresh shell; no production commands belong in it. No import/export flags or persisted Emulator data are used.

From API root, check ports 8083, 9098, 4001, 4401, 4501, 9151 before starting. If occupied, identify the existing suite; do not start another or stop an unrelated process. Never touch 8080/4200. With all ports free:

```powershell
Remove-Item Env:GOOGLE_APPLICATION_CREDENTIALS -ErrorAction SilentlyContinue
$env:PATH = "$env:JAVA_HOME\bin;" + $env:PATH
npx --yes firebase-tools emulators:exec --only auth,firestore --project burapa-ed6dd --config firebase.json "powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts/test-emulator.ps1"
```

For the full build plus migration/restore/transaction Emulator tests, use:

```powershell
npx --yes firebase-tools emulators:exec --only auth,firestore --project burapa-ed6dd --config firebase.json "powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts/test-emulator.ps1 -FullVerify"
```

If Maven's global mirror is unavailable, create an external temporary settings file pointing at Maven Central and add `-MavenSettings C:\path\to\temporary-settings.xml` inside the quoted script command. The runner uses it with both `-gs` and `-s`; it never changes global settings. Remove that temporary file afterward. Maven must be on PATH.

For an existing verified suite, set FIRESTORE_EMULATOR_HOST=127.0.0.1:8083 and FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9098, then run `./scripts/test-emulator.ps1 [-FullVerify] [-MavenSettings ...]` without starting another suite. The SDK targets are hard-coded loopback, checked before connecting, and ADC is rejected. Fixtures have random synthetic IDs; there is no collection-wide reset/delete. Stopping the suite discards these ephemeral fixtures.

Coverage:

- Three rounds of simultaneous same-version seed HTTP writes: exactly one 200, one JSON 409, version advances once and the winner is retained.
- Concurrent equivalent normalized flower names: one 201 and one JSON 409, exactly one deterministic document.
- Provisioning resumed after reservation, Auth creation, profile preparation or Auth enable: same UID/email, one managed profile, ACTIVE reservation, enabled Auth user. Subsequent completed create returns conflict rather than duplicating.
- Real DAO late commit after an unchanged read: the read does not prove failure; stale-version replay cannot overwrite the committed data, and later conflicting data is visible by version/readback.
- Non-opt-in guard test rejects missing/remote/wrong-port targets and external credentials before connection.

The environment opt-in is RUN_TRANSACTION_EMULATOR_TEST=true. A normal `mvn clean verify` intentionally skips these tests. The commands above explicitly enable and execute them; report their actual results separately. RUN_FIREBASE_LIVE_SMOKE stays false. Neither this suite nor a successful build verifies a deployed container, RAM/load, production smoke, production restore or release rollback.


## Executed checkpoint: 2026-10-28

Temurin 25.0.5 / Maven 3.9.12, external per-command Central settings, fresh ephemeral Auth/Firestore suite: `-FullVerify` completed BUILD SUCCESS. 104 tests discovered, 103 passed, zero failures/errors, one **live credential smoke** intentionally skipped. All seven TransactionEmulatorTest cases ran (including four provisioning interruption stages), plus target guard, import/rerun and synthetic restore/readback tests. No necessary Emulator case was skipped. The suite was stopped by emulators:exec afterward. No production credentials, production reads/writes, deploys or resources were used. The first runner attempt failed before Maven because Windows PowerShell treats Java's stderr version output as an error; the runner now checks the JDK release file and Maven still enforces Java 25.
