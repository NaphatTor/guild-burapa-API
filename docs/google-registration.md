# Google registration

See the companion UI repository's `docs/google-sign-in.md` for user flow and provider setup. Production enablement and deployment are separate from the local code change.

| Method | Route under `/api/v1` | Authorization | Body/result |
| --- | --- | --- | --- |
| GET | `/auth/registration` | Verified Firebase UID with Google linked | Own uid/gameName/email/status; NEW or BLOCKED when there is no request |
| POST | `/auth/registration` | Same | `{gameName}` → PENDING; repeat requests return existing state |
| GET | `/admin/registrations` | Active ADMIN | Up to 100 PENDING requests |
| POST | `/admin/registrations/{uid}/approve` | Active ADMIN | `{username, memberId}` → active MEMBER profile |
| POST | `/admin/registrations/{uid}/reject` | Active ADMIN | No content needed; marks REJECTED |

Only the exact GET/POST registration path bypasses application-profile lookup. Token verification still runs; the resulting identity has zero application roles. All other routes retain their existing role/active checks. RegistrationService checks Firebase provider data server-side and refuses disabled accounts.

Registration lives in a separate `registrations` collection. Pending/rejected users have no profile and no inventory access. Disabled/provisioning/existing profiles cannot use registration to regain access. Approval checks an active member, username reservation, legacy username collisions and existing member mappings within one Firestore transaction before creating a MEMBER profile and username reservation. Approval retries succeed only for the same active approved mapping. Rejection is idempotent and cannot override approval.

No password, access token, Google token or client secret is stored in registrations. No Firestore client access or rules changes are required. This implementation adds no billing upgrade and no automatic account merge.
