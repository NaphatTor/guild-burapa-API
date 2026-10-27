# Spring Boot free-hosting assessment

Checked 2026-10-27. **Evaluation only; no provider has been selected or deployed.**

Follow-up: the owner subsequently approved Java 25 LTS and Angular cold-start handling. See [container-evaluation.md](container-evaluation.md) for current configuration and verified tests. All Java 24 timings below remain historical baseline evidence; they have not been relabeled as Java 25/container measurements.

Owner constraints: no spending, no card, no Cloud Run, no Firebase Blaze upgrade. Frontend remains Firebase Hosting Spark within its free quotas. At this initial measurement Backend used Spring Boot 4.1.2 and Java 24. That initial assessment changed no application configuration or production resource.

## Candidates from official sources

| Provider | No-card path and free resources | Assessment |
| --- | --- | --- |
| Render Free | Provider explicitly states no card required; 0.1 CPU / 512 MB RAM | First candidate to evaluate, not yet selected. |
| Railway Free | No card required; $5 trial for 30 days, then $1 monthly usage credit; maximum 0.5 GB RAM / 1 vCPU after trial | Limited credit, not a guarantee of continuous uptime. Restricted trial networking may interfere with Firebase. |
| Koyeb Free | 512 MB / 0.1 vCPU exists, but its own billing FAQ requires a card | Excluded by the owner's constraint. |

Sources: [Render no-card statement](https://render.com/articles/platforms-with-a-real-free-tier-for-developers-in-2026), [Render compute plans](https://render.com/docs/compute-plans), [Railway pricing](https://railway.com/pricing), [Railway trial](https://docs.railway.com/pricing/free-trial), [Koyeb billing FAQ](https://www.koyeb.com/docs/faqs/pricing).

Render Free sleeps after 15 idle minutes and usually takes about one minute to resume. It grants 750 instance-hours per workspace/month. Its filesystem is ephemeral; free services have no persistent disk, shell or one-off jobs. Unusually high service-initiated public traffic, including external database access, can cause suspension. The provider does not recommend Free for production. See [Free limitations](https://render.com/docs/free).

Hobby includes 5 GB outbound bandwidth and 500 standard build minutes/month. Without a payment method, excess bandwidth suspends services; excess build usage disables new builds. Keep the account without a payment method and stop if onboarding asks for one. Never enable a paid compute plan, performance build pipeline or paid add-on. See [bandwidth](https://render.com/docs/outbound-bandwidth), [pricing](https://render.com/pricing?trk=public_profile__reactions-text) and [free usage limits](https://render.com/docs/free).

## Actual application measurement

The current API JAR was tested on Windows with OpenJDK **24.0.1**, local Firestore 8083 and Auth 9098. A separate process listened on 127.0.0.1:8084 for each of three runs. Existing services on 8080/4200/8082 were not stopped or reconfigured.

The test set process-local Firebase Emulator variables, local profile and an empty credential-file variable. It created only synthetic MEMBER/Auth/member fixtures in the local emulators; no ADMIN was bootstrapped. Tokens/passwords stayed in process memory and are absent from this report and Git. No existing documents were deleted or changed.

JVM flags used:

```text
-Xms64m -Xmx256m -XX:MaxMetaspaceSize=128m
-XX:ReservedCodeCacheSize=48m -Xss512k
-XX:ActiveProcessorCount=1 -XX:+ExitOnOutOfMemoryError
```

These flags were passed only to the benchmark processes. They are not committed production JVM settings. ActiveProcessorCount controls JVM ergonomics, not a 0.1-CPU execution quota. Xmx limits heap, not total process memory.

| Run | Process start to health 200 | Start to Firestore readiness 200 | Peak working set | Sampled peak private memory | 120 concurrent protected reads |
| --- | --- | --- | --- | --- | --- |
| 1 | 5.522 s | 5.905 s | 299.27 MiB | 315.59 MiB | 120/120, batch 1.819 s |
| 2 | 4.372 s | 4.770 s | 302.89 MiB | 320.20 MiB | 120/120, batch 1.817 s |
| 3 | 4.953 s | 5.406 s | 304.62 MiB | 322.59 MiB | 120/120, batch 1.497 s |

Each run checked `/api/v1/health`, `/api/v1/health/ready`, missing-token `/api/v1/auth/me` = 401, then dispatched 30 requests each to `/auth/me`, `/members`, `/flowers` and `/inventory` using a synthetic MEMBER Bearer token. All three runs passed with no JVM OutOfMemoryError. Idle working set after five seconds was 285.90–287.04 MiB. Only the processes created by this assessment were terminated afterward. Raw logs/results remain ignored and are not committed.

Interpretation: preliminary native-process memory usage is encouraging, but **Render Free is not validated**. This is a short read-only workload, not a 30-user endurance/write/conflict test. JVM starts used warm OS file caches. The measurements exclude provider routing/wake-up, image pulls, production TLS/network latency and regional Firestore latency. Windows working set/private bytes are not Linux cgroup memory accounting. The test applied neither an OS-wide 512 MB cap nor a 0.1-CPU quota, and sampled private memory can miss brief spikes.

## Container blocker and acceptance still pending

Docker CLI 29.4.0 is installed, but the Linux Engine pipe `dockerDesktopLinuxEngine` is missing. A normal background launch of Docker Desktop and subsequent status checks did not make the Engine available. No Windows/WSL settings, account agreement or Docker subscription was changed. **No container build or container benchmark passed.** A Java 25 Dockerfile is now prepared in the follow-up; image/runtime checks are still pending. No Cloud Run configuration is included.

Before selecting Render, restore the local Docker Engine and run the same application in Linux with a hard 512 MB memory limit, no swap allowance and 0.1 CPU. Use only an isolated local emulator network and synthetic users. The existing local profile rejects non-loopback emulator addresses; do not weaken that safeguard just to reach host emulators from a container. The container network/test configuration needs a reviewed solution and tests. No real Firebase credentials may be mounted for this benchmark.

Remaining acceptance includes:

- Three constrained container starts, peak cgroup memory, OOM status and readiness time; image build and supported Java runtime verification.
- Sustained reads and representative writes/conflicts, limited concurrency, and headroom under the 512 MB total limit. Do not translate the native figures into a claim of guaranteed capacity.
- Provider wake-up acceptance after inactivity, only after separate authorization to create a free service. No keep-alive ping workaround is proposed.
- The initial Angular profile timeout was 10 seconds. The approved follow-up now shows connection progress/manual retry and bounds safe GET/HEAD to three 30-second attempts with 1/2-second delays. Provider wake-up acceptance is still pending.
- Confirm external Firebase connectivity and the provider's service-initiated traffic policy. Do not assume a hobby service is exempt from suspension.

## Configuration work after a host decision

Render runs JVM applications through Docker; Dockerfile/.dockerignore is now prepared, but its build/runtime evaluation remains pending. Bind to 0.0.0.0 and the platform's PORT, use the live profile, explicit Hosting CORS origins and the real HTTPS API URL. Keep all Emulator variables absent in live mode. The API already rejects mixed live/emulator configuration. Current production URL remains a placeholder. See [Docker on Render](https://render.com/docs/docker).

Firebase credentials outside Google Cloud need a reviewed runtime-only secret/identity mechanism. A service-account file must never enter Git, a Docker build layer, logs or browser assets. Render can copy secret files into the build context; use an allowlist build context/COPY instructions and explicitly exclude secrets. Runtime secret-file permissions must work for the non-root container user. No credential has been read, created or uploaded here. See [Render Docker secrets](https://render.com/docs/docker-secrets).

Production starter import remains blocked by the existing Emulator-only importer; first ADMIN provisioning and production migration remain separately authorized work. Keep Firebase Spark, deny direct Firestore client access and preserve the existing Spring API architecture.

## Java runtime decision

Java 25 LTS is now approved for the application; the measurements above were made with Java 24 and remain historical. Temurin 24 ended availability in September 2025; its final listed build is 24.0.2+12. It is not a current free security-update stream.

Free alternatives to consider, without changing them automatically: Temurin **25 LTS** (availability at least September 2031), or **21 LTS** (at least December 2029). The owner has approved 25 and native build/tests now pass; container checks remain pending; moving to 21 also requires changing/rebuilding the Java 24 target and checking source compatibility. A Java 24 JAR cannot simply run on Java 21. Paid extended support is outside the owner's zero-cost constraint. Source: [Adoptium support roadmap](https://adoptium.net/support/).

Decision: retain Render Free as the first candidate, Railway Free as a credit-limited alternative, and do not select or deploy either until the remaining constraints and cold-start experience are accepted. No cloud resource, card or Blaze upgrade is authorized by this document.
