# Read cost: in-memory cache and inventory summary

Added 2026-10-29. **Not deployed.** Goal: keep normal guild use inside the Spark daily read quota (50,000 document reads, reset at midnight Pacific time; see https://docs.cloud.google.com/firestore/quotas).

## What changed

| Piece | Where | Behaviour |
|---|---|---|
| In-memory cache | `common/cache/ReadCaches`, `TtlCache` | `GET /flowers`, `GET /members` (also used by `/performance`) and `GET /inventory` results are kept for `app.read-cache.ttl` (env `READ_CACHE_TTL`, default `PT5M`, `PT0S` = off). Simultaneous misses share one load. The cache lives in the single Render instance and is lost when it sleeps. |
| Invalidation | `SeedService.save`, `FlowerService.create/reactivateInactive`, `AdminMemberService.create/patch` | Cleared after every write, also when the write fails (a timeout may follow a commit). A load that overlaps an invalidation is returned but not stored. |
| Inventory summary | `inventorySummary/current` | `{ members: { memberId: [flowerId...] }, complete, updatedAt, rebuiltAt }`. `GET /inventory` reads this one document instead of every member's `seeds` subcollection. |
| Summary upkeep | `SeedDao.save` | Writes `members.{memberId}` with merge in the same transaction as the seed change. Unchanged saves write nothing. |
| Rebuild | `InventoryDao.rebuild` | When the summary is missing, not `complete`, or malformed, the next `GET /inventory` rebuilds it from every member's `seeds` (inactive members included) in one transaction, then sets `complete: true`. |
| Migration | `MigrationStore` | Any seed it adds sets `complete: false`, so the next read rebuilds. |

Firestore rules stay deny-all; only the API reads and writes `inventorySummary`. No index change.

## Read cost (estimate from code, not measured)

| Request | Before | After, cache miss | After, cache hit |
|---|---|---|---|
| `GET /inventory` | 1 + active members + all seed documents (at least 1 per member) + flowers | 1 + 1 summary + active members + flowers (members and flowers shared with their own caches) | 1 |
| `GET /flowers` | 1 + flowers | 1 + flowers | 1 |
| `GET /members` | 1 + active members | 1 + active members | 1 |

The leading 1 is the profile read in `FirebaseBearerTokenFilter`, which is deliberately not cached: a disabled account must stop working at once. A rebuild costs about all member documents + all seed documents once.

## Known limits

- An edit made directly in the Firebase console is visible only after the TTL, and the summary does not see it until a rebuild. To force one, set `inventorySummary/current.complete` to `false`.
- `/performance` is not cached beyond its member list.

## Verification

Unit: `TtlCacheTest`, `InventoryDaoTest`, `InventoryServiceTest`, `SeedDaoBatchReadTest`. Emulator (`RUN_TRANSACTION_EMULATOR_TEST=true`): `InventorySummaryEmulatorTest` covers rebuild from real seeds, per-member merge, `markStale`, and three rounds of a rebuild racing a save.
