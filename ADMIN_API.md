Authoritative implementation plan: [UI plan](https://github.com/NaphatTor/guild-burapa-UI/blob/main/database-api-plan.md).

# Phase 2C — Admin API

All endpoints require a Firebase Bearer token and an active `users/{uid}` profile with role `ADMIN`.
Authorization is enforced by the existing Spring Security route rules and again in the admin services.
Responses never include passwords or internal email addresses.

| Method / path | Request fields | Success |
| --- | --- | --- |
| `POST /api/v1/admin/accounts` | `username`, `temporaryPassword`, `role`, `memberId` | `201` account summary |
| `PATCH /api/v1/admin/accounts/{uid}` | Any of `role`, `memberId`, `active`; unchanged `username` is accepted | `200` account summary |
| `POST /api/v1/admin/accounts/{uid}/reset-password` | `temporaryPassword` | `204`, empty body |
| `POST /api/v1/admin/members` | `gameName`, optional `nickname`, optional `active` | `201` member summary |
| `PATCH /api/v1/admin/members/{memberId}` | Any of `gameName`, `nickname`, `active` | `200` member summary |

Account summaries contain `uid`, `username`, `role`, `memberId`, `active`.
Member summaries contain `memberId`, `gameName`, `nickname`, `active`, `seedVersion`.
There are no delete endpoints or public account registration endpoints.

## Validation

- Username is trimmed and lowercased, must match `[a-z0-9._-]{3,50}`, and maps to `username@burapa-ed6dd.firebaseapp.com`.
- Username changes are rejected in MVP, as required by the root plan; no internal-email migration is performed.
- Passwords are preserved exactly and must contain 6–20 UTF-16 code units. Neither Firestore nor responses store them.
- Roles are exactly `MEMBER` or `ADMIN`. A MEMBER requires a non-null memberId. Any supplied memberId must identify an existing member.
- Account PATCH preserves omitted fields. Explicit `memberId: null` clears the mapping only when the resulting role is ADMIN.
- gameName is trimmed and must contain 1–100 characters. nickname is nullable, trimmed, and at most 100 characters; an empty nickname becomes null.
- New members default to `active: true` and `seedVersion: 0`, with a generated stable UUID.
- Member PATCH preserves seed documents, seedVersion, and createdAt. `active: false` is a soft disable.
- Empty PATCH bodies, unknown fields, wrong JSON types, and malformed document paths are rejected.

## Account creation and partial failures

Firebase Authentication and Firestore cannot share one transaction. Provisioning therefore uses these stages:

1. A Firestore transaction reserves the canonical username in `usernames/{username}` with a generated UID and `state: PROVISIONING`. It also checks existing user profiles, including legacy case variants.
2. Firebase Auth creates the reserved UID with its deterministic internal email and `disabled: true`.
3. A Firestore transaction creates `users/{uid}` with `active: false` and `provisioning: true`.
4. Firebase Auth enables that UID.
5. A Firestore transaction activates the profile and marks the username reservation `ACTIVE`.

A failure retains the reservation and any pending profile; it does not delete Auth users or documents. A retry with the same username, role, and memberId resumes the reserved UID. Once creation is complete, another create returns `409`.
If Auth already created the pending UID, a retry preserves its original password. Use the reset endpoint after successful provisioning when a different password is needed.
An Auth user with a different UID/email is never adopted. Permanent identity conflicts require an administrator to inspect the reservation and Firebase Auth; the API does not delete or overwrite unrelated accounts.

Account `active` and role changes are authoritative in Firestore and checked on every protected API request. PATCH does not mirror the active flag to Firebase Auth's disabled property. Password reset uses Firebase Admin SDK only for an existing managed profile; after the change it revokes the account's refresh tokens, so an old session cannot renew; ID tokens already issued stay valid until they expire (at most one hour).

## Errors and verification

Errors use the existing `{"error":{"code":"...","message":"..."}}` envelope:
`401 AUTHENTICATION_REQUIRED`, `403 ACCESS_DENIED`, `400 INVALID_REQUEST`, `404 NOT_FOUND`, `409 CONFLICT`, `503 DATA_UNAVAILABLE`.
SDK exception messages, rejected password values, and raw request bodies are not included in error responses.

`mvn clean verify` passed with Java 24.0.1 and Maven 3.9.12: 49 tests passed, no failures/errors, and one live credential smoke test skipped. This is the Phase 2C record only; the current `pom.xml` Enforcer requires Java 25 (`[25,26)`) and rejects Java 24.
The Phase 2C tests cover validation, all five routes' ADMIN restrictions, service provisioning order and failure handling, DAO transaction callbacks, SDK error mapping, and response redaction using mocks/test doubles. They do not validate live Firebase access or Emulator transaction concurrency.
Subsequent Phase 3 local integration separately exercised all five Admin operations against Auth/Firestore emulators, including ADMIN/MEMBER restrictions, nullable PATCH, duplicate conflicts and reset-password 204. No Firebase production or live credential check was used. The Angular Admin page now calls these services; its guard/validation/success/error and async DOM rendering are covered by frontend tests. These checks do not establish production readiness.
Maven Central was selected with temporary per-command `-gs`/`-s` settings because the configured global mirror is unreachable. Global Maven settings were unchanged and temporary settings were removed.
