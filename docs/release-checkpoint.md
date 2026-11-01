# Transaction/recovery release checkpoint — 2026-10-28 (NOT deployed)

Tested API source: bdf75600d8b2967145864b3718491ecdd06064c9, including c71937d token-error classification. Tested UI source: e081795b2825780445e71ebe45da64c0d7245e7c, including fd66f85 draft/authorization separation. Subsequent documentation-only commits do not change runtime.

- Java 25.0.5/Maven 3.9.12 full clean verify with fresh real Auth/Firestore Emulator: **104 discovered / 103 passed / one live credential smoke skipped / zero failures/errors**. All seven transaction cases ran; import/rerun and synthetic restore also ran. [Exact commands/prerequisites/evidence](emulator-transactions.md).
- Angular Node 24.22.1 tests **86/86** and production build passed in UI. No API transaction bug was found, so no DAO/service/runtime API change was needed in this chunk.
- The real SDK/DAO tests cover concurrent seeds/flowers, interrupted provisioning and late commit after an unchanged read. Security/JSON tests retain token rejection 401, SDK dependency failure 503, role/ownership checks and no SDK-message leakage.
- UI handles ambiguous writes by locking writes and reading back. Same-version/unavailable data stays unconfirmed; higher matching data is explicitly accepted; higher different data is conflict. No automatic write retries or timeout increase. No per-operation receipt was added, so original-request success/final failure is not inferred when unprovable.
- Production static review passed: Java 25 in Maven/Docker, live 0.0.0.0/PORT, required CORS, external ADC, Emulator-variable rejection, deny-all direct Firestore rules. No production access, private exports, credentials, deploys, billing changes or resource creation occurred. Emulator suite was stopped; 8080/4200 were untouched.

The consolidated [UI release checklist](https://github.com/NaphatTor/guild-burapa-UI/blob/main/firebase/release-checkpoint.md) records deploy order/commands, actual URLs/service IDs, post-deploy checks and rollback. Ready for the owner to authorize the **experimental code release**, not a claim of production acceptance. Recheck the actual Spark/Free plans, auto-deploy Off, runtime metadata and available rollback artifacts when authorized. Deploy the reviewed API commit on the existing Render Free service first, verify readiness, then Hosting-only from UI; no import, ADMIN bootstrap or rules deployment belongs to this release.

Current-revision Docker/container health, constrained RAM/load, real-browser network-loss end-to-end acceptance, production smoke, two-device/post-redeploy persistence, full-production restoration and actual release rollback remain pending. Historical Render container/MEMBER evidence applies to older deployed revisions only. The current task does not execute any deploy/rollback or live health probe.

Operator procedures were checked against official [Render specific-commit deploys](https://render.com/docs/deploys), [Render rollbacks](https://render.com/docs/rollbacks) and [Firebase Hosting CLI/rollback](https://firebase.google.com/docs/cli) documentation. Record actual pre-release deployment IDs before publishing; code rollback does not roll back Firestore/Auth data or safely re-enable revoked credentials. See [backup/restore/rollback](backup-restore-rollback.md).


## 2026-10-29 hardening round (NOT deployed)

Local only. No production access, deploy, billing change or data change occurred.

- Java 25 clean verify with the real Auth/Firestore Emulator and all opt-in suites on (`scripts/test-emulator.ps1 -FullVerify`): **123 tests, 0 failures, 0 errors, 1 skipped** (the live credential smoke, intentionally off).
- A1: container ERROR dispatch is permitted so a real 404/405/415/500 is no longer rewritten to 401. A catch-all handler returns a fixed 500 body and logs only the exception class name. New codes: `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE`, `INTERNAL_ERROR`.
- A2: seed save validates all desired flowers with one batched `getAll` inside the transaction (was one read per flower). Missing or inactive flowers are still rejected; `seedVersion` locking is unchanged.
- A3: `POST /api/v1/flowers` with a name whose document exists but is inactive returns 409 for MEMBER (unchanged) and reactivates it for ADMIN (200). Existing seed links are untouched. No new endpoint.
- A5: an ADMIN profile cannot be demoted or disabled when it is the last active ADMIN (409). The check reads the active ADMIN set inside the patch transaction, so two admins demoting each other at once leave exactly one (Emulator test, 3 rounds).
- A8: reset-password now also revokes the account's refresh tokens. ID tokens already issued stay valid for at most one hour.
- Emulator tests added: concurrent demotion, ADMIN-only reactivation. Existing Emulator tests for same-`seedVersion`, concurrent normalized flower names and interrupted provisioning retry ran and passed.

Deploy order, commands and rollback are unchanged from the section above and the [UI release checklist](https://github.com/NaphatTor/guild-burapa-UI/blob/main/firebase/release-checkpoint.md). No Firestore index, rule or data migration is needed for this API change. Rollback is a Render rollback to the previously recorded deployment ID.

## 2026-10-29 guild performance release (code only)

- New `performance` package: rounds, scores (SCORE / NO_SCORE / ABSENT, missing = not recorded), cumulative donation snapshots, pass threshold, and an Emulator-only sheet importer. Contract in [performance.md](performance.md). New collections only; `members` is read, never written; seeds, flowers, accounts and auth unchanged; rules and indexes unchanged.
- Gates before deploy: `clean verify` with all four local Emulator opt-ins: 146 run, 0 failed, 1 skipped (live credential smoke), with one test excluded and run on its own: `TransactionEmulatorTest#adminsDemotingEachOtherAtTheSameTimeLeaveExactlyOneActiveAdmin` assumes no other active ADMIN exists, but the shared local Emulator holds the E2E `e2eadmin`; with that account temporarily inactive the test passed (1/1) and the account was restored. No admin code changed.
- Free-tier impact: Firestore reads only on page use (estimate in performance.md); no scheduled job, no new service, Firebase Spark and Render Free unchanged.

### Deployed 2026-10-29 (+07)

- API: Manual Deploy on the existing Render Free service by the owner (intended commit a4137e0). After deploy: `/health` 200, `/health/ready` 503 once during cold start then 200, `/auth/me`, `/performance`, `/performance/rounds` 401 without a token, CORS preflight from `https://burapa-ed6dd.web.app` 200 with that origin and from an unrelated origin 403. All paths in this line are relative to `/api/v1` (for example `/api/v1/health`); a path outside `/api/v1` also answers 401 without a token, so a 401 alone does not prove the route exists. An unauthenticated probe cannot tell the API revision apart, so the deployed commit is confirmed from the Render Events page, not from these probes.
- UI: `firebase deploy --only hosting` of 70c21ee at about 11:16 (+07), message "UI 70c21ee guild performance". Fresh browser context: `/inventory/member`, `/inventory/overview` and `/admin` redirect to login with the return URL, no console error, no Emulator banner, only `burapa-ed6dd.web.app` requested, served bundle contains the new performance calls. Previous Hosting release for rollback: 2026-10-29 09:06:13 (+07).
- Not done by tooling: signed-in smoke (ADMIN and MEMBER) because production passwords are entered only by the owner. No production data was written and no sheet data was imported.
