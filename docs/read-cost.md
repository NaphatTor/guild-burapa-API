# Read cost: in-memory cache and inventory summary

Added 2026-10-29. **Not deployed.** Goal: keep normal guild use inside the Spark daily read quota (50,000 document reads, reset at midnight Pacific time; see https://docs.cloud.google.com/firestore/quotas).

## What changed

| Piece | Where | Behaviour |
|---|---|---|
| In-memory cache | `common/cache/ApiReadCaches`, `TtlCache` | `GET /flowers`, `GET /members` (also used by `/performance`), `GET /inventory` and the four `GET /performance` reads (overview per `recentRounds`, `rounds`, and per-member `scores` and `donations`) are kept for `app.read-cache.ttl` (env `READ_CACHE_TTL`, default `PT5M`, `PT0S` = off). Simultaneous misses share one load. The cache lives in the single Render instance and is lost when it sleeps. |
| Invalidation | `MemberFlowerInventoryService.save` (members and inventory: `MemberSummary` carries `seedVersion`), `FlowerService.create/reactivateInactive`, `AdminMemberService.create/patch` (also performance), every `GuildLeaguePerformanceService` admin write | Cleared after every write, also when the write fails (a timeout may follow a commit). A load that overlaps an invalidation is returned but not stored. Performance entries are kept per parameter, at most 512 per key; past that the key is reset. |
| Inventory summary | `inventorySummary/current` | `{ members: { memberId: [flowerId...] }, complete, updatedAt, rebuiltAt }`. `GET /inventory` reads this one document instead of every member's `seeds` subcollection. |
| Summary upkeep | `MemberFlowerInventoryFirestoreDao.save` | Writes `members.{memberId}` with merge in the same transaction as the seed change. Unchanged saves write nothing. |
| Rebuild | `GuildFlowerInventoryFirestoreDao.rebuild` | When the summary is missing, not `complete`, or malformed, the next `GET /inventory` rebuilds it from every member's `seeds` (inactive members included) in one transaction, then sets `complete: true`. |
| Migration | `MigrationStore` | Any seed it adds sets `complete: false`, so the next read rebuilds. |

Firestore rules stay deny-all; only the API reads and writes `inventorySummary`. No index change.

## Read cost (estimate from code, not measured)

| Request | Before | After, cache miss | After, cache hit |
|---|---|---|---|
| `GET /inventory` | 1 + active members + all seed documents (at least 1 per member) + flowers | 1 + 1 summary + active members + flowers (members and flowers shared with their own caches) | 1 |
| `GET /flowers` | 1 + flowers | 1 + flowers | 1 |
| `GET /members` | 1 + active members | 1 + active members | 1 |
| `GET /performance` | 1 + rounds + scores of the window (every member, departed included) + all latest donations + settings | same as before | 1 |
| `GET /performance/rounds`, `.../members/{id}/scores`, `.../donations` | 1 + their own documents | same as before | 1 |

The leading 1 is the profile read in `FirebaseBearerTokenFilter`, which is deliberately not cached: a disabled account must stop working at once. A rebuild costs about all member documents + all seed documents once.

## Known limits

- An edit made directly in the Firebase console is visible only after the TTL, and the summary does not see it until a rebuild. To force one, set `inventorySummary/current.complete` to `false`.
- Performance writes made outside the API (the sheet importer CLI or the console) are visible only after the TTL.

## Verification

Unit: `TtlCacheTest`, `ApiReadCachesContractTest`, `GuildLeaguePerformanceServiceTest`, `GuildFlowerInventoryFirestoreDaoTest`, `GuildFlowerInventoryServiceTest`, `MemberFlowerInventoryBatchReadTest`. Emulator (`RUN_TRANSACTION_EMULATOR_TEST=true`): `GuildFlowerInventorySummaryEmulatorTest` covers rebuild from real seeds, per-member merge, `markStale`, and three rounds of a rebuild racing a save.
