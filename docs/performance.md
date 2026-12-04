# Guild performance: race scores and cumulative donations

Added 2026-10-29. **Not deployed.** Seeds, flowers, accounts and authentication are untouched: this feature only reads `members` and writes its own collections.

## Firestore

| Path | Fields | Notes |
| --- | --- | --- |
| `competitionRounds/{roundNo}` | `roundNo`, `date` (yyyy-MM-dd) | Open ended; a duplicate `roundNo` is `409 CONFLICT`. |
| `competitionScores/{roundNo}_{memberId}` | `roundNo`, `memberId`, `kind`, `score` | `kind` is `SCORE` (0 included), `NO_SCORE` (in the guild, not on the board) or `ABSENT` (not in the guild). **No document = not recorded yet.** |
| `donationTotals/{memberId}` | `total`, `recordedOn` | Latest cumulative snapshot = newest `recordedOn`. Snapshots are never added together. |
| `donationTotals/{memberId}/updates/{id}` | `total`, `recordedOn` | Every update. Imports use id `import-{date}` so a rerun rewrites instead of duplicating. |
| `settings/performance` | `passThreshold` | Missing document means 230. |

Firestore rules stay deny-all; only the API reads and writes. Equality and `in` queries use single-field indexes, so `firestore.indexes.json` is unchanged.

## API

| Method | Path | Role |
| --- | --- | --- |
| GET | `/api/v1/performance?recentRounds=6` | MEMBER, ADMIN. All rounds, active members only, scores for the newest `recentRounds` rounds. |
| GET | `/api/v1/performance/rounds` | MEMBER, ADMIN. Rounds and threshold only. |
| GET | `/api/v1/performance/members/{memberId}/scores` | MEMBER, ADMIN. Every round for one active member (404 for a member who left). |
| GET | `/api/v1/performance/members/{memberId}/donations` | MEMBER, ADMIN. Latest snapshot plus history. |
| POST | `/api/v1/admin/performance/rounds` | ADMIN. `{"roundNo":8,"date":"2026-11-08"}` |
| PATCH | `/api/v1/admin/performance/rounds/{roundNo}` | ADMIN. `{"date":"2026-11-09"}` |
| PUT | `/api/v1/admin/performance/rounds/{roundNo}/scores` | ADMIN. Up to 200 entries, all or nothing. `kind` `CLEAR` returns a member to "not recorded". |
| POST | `/api/v1/admin/performance/members/{memberId}/donations` | ADMIN. `{"total":6980,"recordedOn":"2026-10-25"}` |
| PUT | `/api/v1/admin/performance/settings` | ADMIN. `{"passThreshold":230}` |

Members who leave (`members.active = false`) disappear from every list; their stored history is kept. Writes for inactive members are rejected.

**Read cost (estimate, not measured):** one overview load is about rounds + 6 × active members + active members × 2 + 1 documents, roughly 300 for 34 members. The Spark daily read quota (50,000) allows about 160 such loads a day without caching. Since 2026-10-31 the result is cached for the read-cache TTL and cleared by every admin write, see [read-cost.md](read-cost.md).

## Importing the guild sheet

Nothing is matched by name similarity, and members marked `ออก/พ้นสภาพ` are skipped. The importer has **no production mode**; production import needs separate authorization and a reviewed run.

1. In Google Sheets, download each tab as CSV (`File > Download > Comma-separated values`): `Master` and `บริจาค`. Keep them under the ignored `migration-private/` folder.
2. Write `migration-private/performance-mapping.json`. Every active sheet name must map to a confirmed `memberId` (or `null` to skip it on purpose). Every column whose header starts with `บริจาค`, in either CSV, must be listed with the date its cumulative total was read, or with `null` to skip it on purpose; an unlisted column stops the import (`DONATION_COLUMN_NOT_MAPPED`) so no history is dropped silently. Dates are confirmed by a person, never inferred:

```json
{
  "members": {
    "<name exactly as in the sheet>": "<memberId from Firestore>",
    "<another sheet name to leave out>": null
  },
  "donationColumns": {
    "บริจาค รอบ 3 (สะสม)": "<yyyy-MM-dd>",
    "บริจาค รอบ 4 (สะสม)": "<yyyy-MM-dd>",
    "บริจาครอบ 6 (25 ต.ค. 69)": "2026-10-25"
  }
}
```

3. Dry runs, then apply to the local Emulator only:

```powershell
.\scripts\import-performance.ps1 -Master migration-private\master.csv -Donations migration-private\donations.csv -Mapping migration-private\performance-mapping.json
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8083'
.\scripts\import-performance.ps1 -Master ... -Mapping ... -CheckEmulator
.\scripts\import-performance.ps1 -Master ... -Mapping ... -Apply
```

The console prints counts only; names and issues go to a new JSON report under `migration-private/`. Exit code 2 means a fix is needed (unmapped name or donation column, unreadable cell or date, a memberId that is missing or inactive, a round whose stored date differs). Rerunning is safe.

Round columns become rounds only when they have a date or a value; dates such as `20-ก.ย.-69` are read as Buddhist-era two-digit years. Cells: number = `SCORE`, `-` = `ABSENT`, `ไม่มีคะแนน` = `NO_SCORE`, empty = not recorded.

## Tests (2026-10-29)

- `mvn test`: 143 run, 0 failures, 9 skipped (other opt-in Emulator suites). `GuildLeaguePerformanceEmulatorTest` (4) ran against the local Emulator with `RUN_PERFORMANCE_EMULATOR_TEST=true`.
- `clean verify` and the import wrapper were not run: the local API JAR was locked by a running process.
- UI: `npm test` 97 passed, `ng build` passed; browser check at 390, 820 and 1280 px against the Emulator.

## Reading the real sheet (checked 2026-10-29)

- Use the Google Sheets CSV export of each tab (File, Download, CSV). The donation tab keeps a status summary and analysis tables under the member table; the importer stops at the row that starts with "สรุป" and never reads what follows (a test pins this).
- Mapping keys for donation columns must match the header text exactly. The real headers are `บริจาครอบ 3 (สะสม)`, `บริจาครอบ 4 (สะสม)` and `บริจาครอบ 6 (25 ต.ค.69)` on the donation tab and `บริจาครอบ 6 (สะสม)` on the Master tab, with no space between `บริจาค` and `รอบ`.
- A placeholder such as `<กรอก memberId ที่ยืนยันแล้ว>` used for several members is reported as `INVALID_MEMBER_ID` and `MEMBER_ID_MAPPED_TWICE`, and their donations then also collide as `DONATION_CONFLICT_SAME_DATE`. Those errors disappear once every member has its own real memberId.
- memberId values must come from `GET /api/v1/members` on the target (names there are the member's `gameName`); do not derive them from a name hash. On Production only three members use the `legacy-` hash form, the others have random ids.
## Importing into Production (add-only, run once on 2026-10-29)

The Java importer still has no Production mode. Production goes through the existing ADMIN endpoints with a sender that only adds:

1. Offline: `java ... PerformanceImportCli --master ... --donations ... --mapping ... --report migration-private\r.json --payload migration-private\payload.json` writes the hand-over file. Departed and skipped names are not in it.
2. `scripts/performance-production-import.mjs` reads the target first (members, rounds, scores, donation history) and writes only what is missing, using only `POST /admin/performance/rounds`, `PUT /admin/performance/rounds/{n}/scores` and `POST /admin/performance/members/{id}/donations`. It never calls a member endpoint, never sends `CLEAR`, and refuses the whole run when any payload member is not active.
3. Existing data is kept: an existing round with another date is skipped with its scores; a member who already has a score in a round keeps it; a member who already has any donation data gets none of the snapshots (a same-day or newer snapshot would move "latest"). Scores and donation history are re-read right before each write. A rerun writes nothing.
4. `runImport(api, payload, { apply: false })` is the default dry run (GET only). Writing needs `{ apply: true, confirm: 'WRITE-NEW-ONLY' }` and the owner's separate go-ahead.

Checked: `node --test scripts/performance-production-import.test.mjs` (9 pass; removing the "score already recorded" guard makes a test fail), `PerformanceImportPayloadTest`, and 18 checks against the real local API on the Auth/Firestore Emulator (dry run writes nothing, apply, rerun, existing score/donation/round kept, departed member refused, member list unchanged).

Result (2026-10-29, owner-authorized, through the owner's own ADMIN session): Production was empty before (0 rounds, 0 scores, 0 donation snapshots). The sender wrote 6 rounds, 204 scores and 79 donation snapshots for 34 active members with 0 skipped, 0 refused and 0 problems. A read-back from the live API matched the hand-over file on every round date, all 204 scores and all 34 members' snapshots and latest totals. Member list stayed at 34 active; the 13 departed members were not imported. Donation dates for rounds 3 and 4 (2026-10-04, 2026-10-11) were inferred from the race dates, not read from the sheet. The sender is not meant to be rerun on this data: a member who already has donation data is skipped on purpose.
