# Legacy migration CLI

The complete workflow, private export schema, identity review, member/account linking and Emulator-only first-ADMIN procedure live in the [UI migration guide](https://github.com/NaphatTor/guild-burapa-UI/blob/main/migration/README.md). The authoritative plan is [UI database-api-plan.md](https://github.com/NaphatTor/guild-burapa-UI/blob/main/database-api-plan.md).

Build this repository with Java 25 LTS and Maven first. From this root, use `scripts/migrate.ps1 -InputFiles <canonical-export>` for an offline dry-run. Add `-CheckEmulator` for read-only preflight, or explicitly `-Apply` for an additive local import. Emulator operations accept only `FIRESTORE_EMULATOR_HOST=127.0.0.1:8083` or `localhost:8083`, fixed project `burapa-ed6dd`; there is no production mode. No credential is required or copied. Spring is not started by the CLI.

Keep every source export, mapping and report under ignored `migration-private/`. Reports contain private member mapping data. Use new report filenames on each call, review all warnings/errors before apply, and keep original browser snapshots unchanged outside Git. No user/Auth provisioning, destructive rollback or source deletion is implemented. The tool adds missing members/flowers/seeds and preserves existing metadata; repeat imports do not create duplicates.

The opt-in `MigrationEmulatorTest` requires the existing Firestore Emulator at 8083 and `RUN_MIGRATION_EMULATOR_TEST=true`. It uses synthetic fixtures only. Keep `RUN_FIREBASE_LIVE_SMOKE=false` and `GOOGLE_APPLICATION_CREDENTIALS` unset/empty. No new Emulator Suite needs to be started if one is already running.

The owner has confirmed the current source is repository starter only, with no real browser-entered data. Revalidation found 13 members, 65 flowers and 79 seed links, with no invalid/duplicate records or warnings. The existing Emulator already contained this set; two more imports created/updated zero records. No browser export is needed for this source. Follow the linked UI guide's confirmed-source section; do not automatically combine future browser data with starter records.

## Separately authorized production command (2026-10-28)

The statements above describe the original Emulator command, which remains unchanged. An explicitly authorized production starter migration now uses scripts/migrate-production.ps1 with required project/database/source hash/private report and a backup before apply. See [production safeguards and evidence](../docs/deployment.md). Reports/backups must be outside every Git checkout; never copy them into source or weaken the original Emulator guard. Actual apply/rerun succeeded with 13 members / 65 flowers / 79 seed links and zero changes on rerun.
