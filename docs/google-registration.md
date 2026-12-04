# Google registration

See the companion UI repository's `docs/google-sign-in.md` for user flow and provider setup. Production enablement and deployment are separate from the local code change.

| Method | Route under `/api/v1` | Authorization | Body/result |
| --- | --- | --- | --- |
| GET | `/auth/registration` | Verified Firebase UID with Google linked | Own uid/gameName/email/status; NEW or BLOCKED when there is no request |
| POST | `/auth/registration` | Same | `{gameName}` → PENDING; repeat requests return existing state |
| GET | `/admin/registrations` | Active ADMIN | Up to 100 PENDING requests |
| POST | `/admin/registrations/{uid}/approve` | Active ADMIN | `{username, memberId}` → active MEMBER profile |
| POST | `/admin/registrations/{uid}/reject` | Active ADMIN | No content needed; marks REJECTED |

Only the exact GET/POST registration path bypasses application-profile lookup. Token verification still runs; the resulting identity has zero application roles. All other routes retain their existing role/active checks. MembershipRegistrationService checks Firebase provider data server-side and refuses disabled accounts.

Registration lives in a separate `registrations` collection. Pending/rejected users have no profile and no inventory access. Disabled/provisioning/existing profiles cannot use registration to regain access. Approval checks an active member, username reservation, legacy username collisions and existing member mappings within one Firestore transaction before creating a MEMBER profile and username reservation. Approval retries succeed only for the same active approved mapping. Rejection is idempotent and cannot override approval.

No password, access token, Google token or client secret is stored in registrations. No Firestore client access or rules changes are required. This implementation adds no billing upgrade and no automatic account merge.

## Deployment evidence — 2026-11-03 (+07)

- Owner authorized commit, push and deployment in chat. Source `a52676e370a293a41301ee87432f5903ed4ebf89` was pushed to main and manually deployed on the existing Render Free service `srv-dbgju0m7bikc73ad25cg`.
- Render deployment `dep-dbkvc2d9fdbs73cetc4g` visibly reports Deploy succeeded / Live for that exact commit. Previous live deployment for rollback: `dep-dbjmu7ff3r2c73cij8s0`, source `c4988ba6b53737daf0b97f8512798cd61ba07585`.
- Readiness returned 200 UP; one later cold probe returned 503 DOWN and the next bounded probe returned 200 UP. Missing-token `/auth/me` and `/auth/registration` returned 401. No authenticated production data write was performed.
- Full local Maven verify passed: 196 run, zero failures/errors, 17 opt-in skipped. The Windows test JVM used an external temporary directory to avoid the unrelated Git checkout at the user-profile root; no guard/test was bypassed.
- Companion UI source `004e1f687f6cac0e054e0fa85bacf7b9e57b67fd` is pushed but Hosting publication is pending Firebase CLI authentication. Firebase Console still showed only Email/Password enabled when inspected; Google provider enablement and real-provider acceptance remain pending. No billing, rules, IAM or runtime secret changes were made.

Follow-up on the same date: after the owner completed CLI login, companion UI `00608ff` (runtime `004e1f6`) was published successfully to Firebase Hosting. Live `main-EPLDZU2X.js` matches the tested build's SHA-256. Post-publication API readiness was 200 UP and unauthenticated registration was 401. The Hosting blocker above is resolved; Google provider enablement/real-provider acceptance remain pending.
