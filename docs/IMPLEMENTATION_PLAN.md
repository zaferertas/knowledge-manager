# Personal Knowledge Hub — Incremental Implementation Plan

**Purpose:** Deliver small, tested vertical slices with a working non-AI notes product before semantic search.  
**Authority:** [PRODUCT.md](./PRODUCT.md) defines behavior; [ARCHITECTURE.md](./ARCHITECTURE.md) defines design; [AGENTS.md](../AGENTS.md) provides the agent workflow; [HOOKS.md](./HOOKS.md) documents executable checks.

## Delivery order and dependencies

```mermaid
flowchart LR
  A[0 Repo setup] --> B[1 Database] --> C[2 Auth] --> D[3 Notes + tags API]
  D --> E[4 Web notes + tags CRUD]
  E --> F[5 Async indexing] --> G[6 Retrieval + RAG API] --> H[7 Ask web UI]
  H --> I[8 Backend + web release gate]
  I --> J[9 KMP shared foundation] --> K[10 Android native]
  J --> L[11 iOS native]
  K --> M[12 Mobile release gate]
  L --> M
```

**Hard order:** Milestones **0–4 = independently usable note CRUD**, with no Ollama dependency. **No semantic retrieval, RAG endpoint, or Ask UI before Milestone 4 exits.** Indexing is a later enhancement; **no real native mobile implementation before Milestone 8 exits**. Android and iOS development can proceed in parallel after the shared KMP foundation is verified. Do not mistake a responsive web app for a native mobile release.

Work one milestone or coherent sub-step at a time. A milestone is complete only when its exit criteria and tests have been **run and recorded**, not when files merely exist. Record command results in the PR/task report, and keep root scripts/CI accurate. Use [automated checks](./HOOKS.md) alongside behavioral tests; no hook can prove user isolation or AI groundedness from source-text matching alone.

**Suggested agent prompt:** “Read AGENTS.md and the owning docs, inspect code, implement only Milestone N / Step X, and report files changed, real checks run, blockers and next step.”

## Phase A — Usable notes product (before AI)

### Milestone 0 — Monorepo, hooks, and reproducible tooling

**Goal:** A clean checkout can run the minimum API/web scaffold and database.

- [x] Create pnpm workspace with a tested pinned `packageManager` value, buildable NestJS API and React/Vite app, shared configuration only when used, and runnable worker entrypoint once needed.
- [x] Provide PostgreSQL + pgvector through Docker Compose, env example, migration/setup instructions, root README, and basic health endpoint.
- [x] Create **only** `apps/mobile/README.md` describing the deferred KMP, Compose and SwiftUI modules; no fake native project.
- [x] Wire tested root scripts (`lint`, `typecheck`, `test`, `test:integration`, `build`) and extend CI to run them against real PostgreSQL/pgvector; ensure synthetic fixtures and deterministic fake AI providers.
- [x] Activate and verify [agent/Git hooks](./HOOKS.md), configure protected branches/required checks, and document developer setup.

**Tests:** Clean install/start, Postgres/pgvector smoke, API health, Git hook failure/success, CI run.

**Exit:** Reproducible scaffold and enforced CI, with no private data committed; native folder is a placeholder only.

**Verification:** The frozen install, lint, typecheck, hook tests, API health test, pgvector smoke and build passed via `node scripts/verify.mjs ci`. Git uses `.githooks` locally. The [hosted Guardrails run](https://github.com/zaferertas/knowledge-manager/actions/runs/44921080300) passed on the scaffold commit. The repository owner confirmed the Codex lifecycle hooks run successfully in a fresh session and GitHub blocks merges to `main` until the required `guardrails` check passes.

### Milestone 1 — Relational database foundation

**Goal:** Reproducible schema for users, sessions, notes and tags; embedding tables can be created now but are not active.

- [x] Implement Drizzle migrations for `users`, `sessions`, `notes`, `tags`, `note_tags`, `note_embeddings`; define keys, ownership constraints, timestamps, revisions and deletion cascades as in Architecture.
- [x] Add owner-scoped pagination/indexes, tag uniqueness and composite note/tag ownership constraints.
- [x] Initialize Graphile Worker schema using its supported migration mechanism; job execution is introduced in Milestone 5.
- [x] Add synthetic seed data and migration instructions. Never rewrite an already-applied migration; add a successor.

**Tests:** Empty-DB migration; uniqueness, FK/cascade and ownership constraint tests; pgvector insert/read on real Postgres.

**Exit:** Schema reconstructs from scratch and constraints reject cross-user associations.

**Verification:** `node scripts/verify.mjs ci` passed locally against PostgreSQL 17 with pgvector. The integration test ran migrations twice on a fresh database and verified uniqueness, both ownership foreign keys, deletion cascades, and synthetic Graphile Worker job enqueue. It also verified 768-dimensional vector insert/read, vector size rejection, and repeatable seeding that preserves edits. The [README](../README.md#database-migrations) documents the migration and seed commands.

### Milestone 2 — Authentication and authorization

**Goal:** Requests identify the correct account securely.

- [x] Add registration/login/logout/`/auth/me`, Argon2id, opaque revocable hashed-at-rest sessions and expiry.
- [x] Implement web cookie/Origin/CSRF/CORS policy, request principal, owner-aware guards and rate limits.
- [x] Document browser deployment origins and error contracts through OpenAPI.

**Tests:** Login/logout/expiry, invalid login, cookie flags, CSRF rejection, protected routes, two-user isolation.

**Exit:** Auth works independently of AI; unauthorized and cross-user requests fail safely.

**Verification:** `node scripts/verify.mjs ci` passed locally against PostgreSQL 17 with pgvector. The auth integration test verified registration, login failures, cookie flags, session hashes, expiry and revocation, rejected Origins and CSRF tokens, credential rate limiting, two-account isolation, and the generated OpenAPI contract. The [README](../README.md#browser-authentication) documents deployment configuration and the browser session flow.

### Milestone 3 — Notes and tags REST API (CRUD first)

**Goal:** All non-AI domain operations work end-to-end against the backend.

- [x] Implement owner-scoped notes create/list/read/update/delete, input bounds, timestamps and pagination.
- [x] Implement tags CRUD, normalized unique names, note-tag replacement/assignment and tag-filtered list.
- [x] Update `content_revision` only when title/body changes; ensure delete cascades. Before indexing exists, expose a truthful `pending` / **not yet indexed** state, not a claim that a queue job has run.
- [x] Generate OpenAPI schemas, stable error responses and DTO validation; ensure an AI outage never blocks note persistence.

**Tests:** All CRUD cases, validation boundaries, page ordering, unchanged updates, cross-user guessed IDs, association ownership and cascades.

**Exit:** Documented non-AI API fully usable without Ollama or a live embedding worker.

**Verification:** `node scripts/verify.mjs ci` passed locally against PostgreSQL 17 with pgvector. The integration suite exercised note and tag CRUD, normalized uniqueness, input bounds, stable pagination and tag filtering, unchanged and concurrent note edits, two-account isolation, atomic tag replacement, deletion cascades, and the generated OpenAPI contract. Notes remained writable without any AI service dependency, and the indexing queue stayed empty throughout the CRUD test.

### Milestone 4 — Web notes-and-tags vertical slice (usable product checkpoint)

**Goal:** A user can register and **create, read, update, delete and organize notes in the browser** before any semantic-search implementation.

- [x] Build typed API client, CSRF-aware cookies and session-expiry behavior.
- [x] Build auth screens, note list/detail/editor/deletion, timestamps, empty/validation/network states and tags CRUD/assignment/filter.
- [x] Show indexing as **not yet available / pending** until Milestone 5 supplies the worker; do not show fake progress or an Ask control that does nothing.
- [x] Add accessible, keyboard-friendly, responsive layout and web UI tests for full CRUD.
- [x] Confirm notes remain editable when Ollama is absent.

**Tests:** Browser E2E register → create → read → edit → tag/filter → delete → log out; two-user access denial in API suite; Ollama-off smoke.

**Exit (mandatory before AI work):** Real end-to-end **web + backend note/tag CRUD** is demoable and tested, with no vector-search or model dependence.

**Verification:** `node scripts/verify.mjs ci` passed with real PostgreSQL and pgvector, including two-account API access denial and database-backed session expiry. `pnpm test:e2e` passed locally using the installed Chromium-based Opera executable. The test covered registration, session restoration, note creation, reading, editing, tag management and filtering, deletion, sign-out, and session loss. It also checked keyboard entry to the editor, a mobile-width layout, validation, and recovery from an interrupted save. Local Ollama was offline during verification. Hosted CI is configured to run the same test using Playwright Chromium.

## Phase B — AI as an additive capability

### Milestone 5 — Durable note indexing (no search UI)

**Goal:** Index persisted notes in the background without changing CRUD behavior.

- [x] Implement `EmbeddingProvider` port, Ollama adapter, model/dimension configuration and document/query input formatting.
- [x] Transactionally enqueue `index-note` through Graphile Worker SQL with note creation/content edits; include a migration/backfill path for notes created in Phase A.
- [x] Make handler idempotent; never keep a DB transaction open over model inference; verify current revision/model before publishing vectors or statuses.
- [x] Handle failed/retried/stale/deleted jobs, AI outage, terminal failures and explicit reindex/retry UX.
- [x] Keep user-owned note data available and changes durable when Ollama is down.

**Tests:** Real PG transactional enqueue, duplicate/stale jobs, deletion race, outage/retry/recovery, model dimension mismatch and Phase-A backfill.

**Exit:** Only current owner-approved note revisions are indexed; CRUD remains available on AI failure. No query-answering feature yet.

**Verification:** `node scripts/verify.mjs ci` passed locally against PostgreSQL and pgvector. The suite verified atomic write and enqueue, legacy backfill, unchanged and tag-only writes, real Graphile retry and recovery with a fake provider, terminal failure, dimension mismatch, duplicate delivery, stale work, deletion during inference, and the owner-scoped retry API. `pnpm test:e2e` passed using Opera’s Chromium executable with Ollama offline. The browser test exercised CRUD and the refresh and retry controls with a simulated failed status. Live Ollama inference was not tested.

### Milestone 6 — Internal retrieval and one-shot RAG API

**Goal:** Securely answer from indexed notes via `POST /api/v1/ask`, without a standalone search page.

- [x] Implement owner-filtered exact cosine retrieval of **ready/current-revision/current-model** embeddings, bounded `topK` and a calibrated relevance threshold.
- [x] Add Ollama answer generation, bounded untrusted-note context, evidence gating and prompt-injection resilience.
- [x] Return backend-authorized source metadata, validate generated citations, and distinguish insufficient evidence from AI timeout and unavailability.
- [x] Document the API contract and verify behavior with deterministic fake-model tests.
- [x] Run the opt-in live-model evaluation and calibrate the cosine threshold with the configured models.

**Tests:** Answerable/unanswerable questions, zero/pending notes, multi-user isolation, stale revisions, fake citations, malicious note text, timeout/unavailable.

**Exit:** API returns supported answers with valid citations or explicit abstention; no separate keyword/semantic results page or persisted chat.

**Verification:** `node scripts/verify.mjs ci` passed with PostgreSQL and pgvector. The integration test exercised owner, revision and model filtering, nearest-neighbor order, relevance gating, citation and excerpt validation, deletion during inference, and distinct timeout and unavailability responses. The browser CRUD regression also passed with Ollama offline.

**Live evaluation:** The 20-question opt-in evaluation completed using `nomic-embed-text`, `qwen2.5:3b`, and a 120-second generation timeout on CPU. At the initial 0.50 cutoff, retrieval found all 16 expected notes. Generation cited the expected note with a supporting excerpt for 8 of 16 supported questions and abstained on all 4 unsupported questions. Live generation took 8.6–79.6 seconds per question. The recorded scores support a new 0.67 cutoff, which retains all 16 expected notes and screens out all 4 unsupported questions in this dataset before generation. The generation metrics come from the 0.50 run.

### Milestone 7 — Add Ask Your Notes to web

**Goal:** Complete the one-shot AI experience without regressing note CRUD.

- [x] Add question form, loading, supported answer, source links to note detail, abstention and recoverable error states.
- [x] Display indexing ready/failed/pending states accurately; make reindex/retry discoverable.
- [x] Keep the editor plain text; do not introduce conversations, keyword search, Markdown editing or chat persistence.

**Tests:** Browser E2E create note → indexing → ask → open source; insufficient evidence; model-off; regression tests for CRUD/tags.

**Exit:** All approved web user journeys work with the same backend APIs.

**Verification:** `node scripts/verify.mjs ci` passed, including PostgreSQL integration tests and both builds. `pnpm test:e2e` passed both browser tests against PostgreSQL and pgvector using Opera's Chromium executable. The Ask test exercised note creation, Graphile indexing, the ready state, the Ask loading state, abstention, model unavailability, a successful follow-up request, and citation navigation. The CRUD test covered the pending state and a simulated failed status, retry, and notes and tags regressions. The suite used deterministic model responses.

### Milestone 8 — Backend + web MVP release gate (mobile dependency)

**Goal:** Establish a stable, tested and documented API/web baseline *before any native-client implementation*.

- [x] CI runs install, build, lint, typecheck, unit, real PG integration, API E2E and web E2E; fake AI default, live Ollama optional.
- [x] Verify OpenAPI schema, auth cookie/CSRF integration, migrations, worker races, cross-user denial and CRUD-to-RAG regression.
- [x] Build synthetic RAG evaluation set (roughly 20–30 questions), record retrieval/source validity, abstention/groundedness and latency evidence; document hardware limitations.
- [x] Complete README (environment, migrations, model setup, troubleshooting), health/observability, redacted logs, security/licensing review and fresh-clone smoke.
- [x] Freeze/version the `/api/v1` contract for mobile consumption; capture outstanding design decisions as ADRs, especially native-session transport.
- [x] Record an explicit **human-reviewed web MVP release decision** and remaining limitations in `docs/releases/web-mvp.json` (approval, CI run, web CRUD E2E, API security and OpenAPI evidence); this file is a required CI/Git gate before adding real `apps/mobile/` code. Only then schedule Milestones 9–12.

**Tests:** Full CI + clean-room run + contract/evaluation evidence, independently repeatable by a reviewer.

**Exit (hard mobile gate):** Stable backend **and** usable, release-ready web app are both verified; API is documented, security-critical tests pass, and the release decision is recorded.

**Verification:** [Guardrails run #14](https://github.com/zaferertas/knowledge-manager/actions/runs/47369412062) passed for `7b670f9` on `main`. The [release review](releases/web-mvp.md) records the local clean-source verification, browser runs, and remaining limitations. The [approval record](releases/web-mvp.json) records the maintainer's sign-off.

## Phase C — Native clients, only after Phase B release

### Milestone 9 — KMP shared foundation and API parity

**Depends on:** Milestone 8 signed off. **Goal:** Shared Kotlin networking/domain foundation that consumes the existing backend without widening MVP scope.

- [x] Replace `apps/mobile/README.md` placeholder with a real buildable Gradle KMP `shared` module plus minimal Android Studio/Xcode integration, no TypeScript imports.
- [x] Define shared DTOs/domain/repository interfaces, Ktor transport, error mapping, pagination, retries/timeouts and contract compatibility from a versioned OpenAPI spec (generated or tested against it).
- [x] Choose and document native auth strategy against cookie-backed sessions: secure Android/iOS credential persistence, CSRF/origin handling, expiry/revocation, logout and no browser `HttpOnly` assumptions. Seek an ADR if API changes are necessary.
- [x] Use platform abstractions for Keystore/Keychain-backed session persistence; never commit tokens or note bodies to logs. Keep first release online-only, with no offline sync.

**Tests:** KMP common unit/contract tests, fake API, real API auth/CRUD smoke on appropriate targets, secure-storage interface tests.

**Exit:** Buildable shared module and verified session + note API parity on Android/iOS targets; any cross-platform API change covered by web regressions.

**Foundation verification:** From `apps/mobile`, `./gradlew --offline :shared:assemble :shared:assembleKnowledgeHubSharedReleaseXCFramework` built the Android AAR and the iOS ARM64 device and simulator slices. `javap` found the shared API path accessor in the AAR, and `xcrun swiftc -typecheck` verified the Swift import against both framework slices. The [mobile setup guide](../apps/mobile/README.md) documents how to consume both outputs. Native session and API parity checks remain open.

**Transport verification:** `:shared:testAndroidHostTest` exercised all 16 user-facing operations against the checked-in OpenAPI contract. The five common fake API tests passed on the Android host and with `:shared:iosSimulatorArm64Test`. They verified pagination, read retries, write failures, redirect handling, timeout and network error mapping, and Ask abstention. The Android AAR and release XCFramework rebuilt successfully. The next step is cookie-backed native session handling and live API parity tests under [ADR-009](adr/009-native-session-transport.md).

**Session progress:** The shared client now keeps the v1 cookie and CSRF token in memory. Five additional fake API tests passed on the Android host and iOS simulator, covering cookie scope, Origin and CSRF headers, expiry and revocation, logout retry, and concurrent session replacement. `pnpm --filter @knowledge-hub/api test:integration` passed against local PostgreSQL. Secure storage, restart recovery, and live HTTPS parity on both platforms remain open.

**Persistence verification:** The Android host and iOS simulator suites passed four shared tests for restoring after restart, obtaining a fresh CSRF token, retrying after network loss, and removing revoked, expired, malformed, or logged-out sessions. `:shared:connectedAndroidDeviceTest` passed on the Android emulator, verifying encryption at rest, origin isolation, reopening, update, and deletion. The Android AAR and the iOS device and simulator frameworks rebuilt. The iOS command-line test runner returned Keychain status `-25291`, and the temporary simulator test app failed to launch, so the iOS Keychain runtime check and live HTTPS parity remain open.

**Live HTTPS verification:** The [mobile smoke fixture](../apps/mobile/README.md#live-https-parity) ran the real Nest API against disposable PostgreSQL data. Android's `:shared:connectedAndroidDeviceTest` passed with OkHttp and Android Keystore storage. The iOS simulator passed the named Darwin test with the in-memory test store. Both runs exercised registration, sign-in, Origin and CSRF rejection, session restore, note CRUD, and server revocation after logout. A separate ad hoc-signed SwiftUI app linked against the release XCFramework passed both phases on a disposable iOS simulator. The first process registered and created and listed a note, then the second process restored the Keychain-backed session with `me()`, read, edited, and deleted the note, and logged out. The Android AAR and the device and simulator XCFramework slices built successfully. Physical-device testing remains part of the later native release gate.

### Milestone 10 — Android native app (Jetpack Compose)

**Depends on:** Milestone 9. **Goal:** Android can complete every approved core journey.

- [x] Implement Compose navigation, login/register/logout and secure session lifecycle.
- [x] Build note list/detail/create/edit/delete; tags CRUD/assignment/filter; indexing status and retry behavior.
- [x] Add one-shot Ask UI, loading/errors/abstention, source-note navigation, accessible labels and rotation/lifecycle recovery.
- [x] Document emulator/device configuration, local backend connectivity and release build steps.

**Tests:** Android instrumented UI smoke + KMP tests; API integration for auth, CRUD/tag, RAG sources and user isolation.

**Exit:** Android app runs against existing `/api/v1`, preserves private credentials securely, and passes core journeys without new backend feature work.

**Verification:** `:androidApp:connectedDebugAndroidTest` passed on the Android 17 emulator using the real HTTPS v1 API, PostgreSQL, Graphile Worker, and deterministic model responses. The journey covered registration, sign-in/sign-out, encrypted session restoration, draft recovery on activity recreation, note and tag CRUD, tag assignment and filtering, reindexing, and Ask error, abstention and citation navigation. `:androidApp:assembleRelease` and `:androidApp:lintDebug` passed. `:shared:testAndroidHostTest` passed 15 tests, including the OpenAPI contract check, and `:shared:iosSimulatorArm64Test` passed 14. `:shared:connectedAndroidDeviceTest` passed 16, including Android Keystore storage and live HTTPS parity. The release manifest and APK excluded the debug fixture CA. `node --env-file-if-exists=.env scripts/verify.mjs ci` passed the backend integration suite, including account isolation and RAG evidence validation, and `pnpm test:e2e` passed both web tests. See the [Android setup and smoke commands](../apps/mobile/README.md#android-studio). Physical-device checks and release signing remain part of the native release gate.

### Milestone 11 — iOS native app (SwiftUI)

**Depends on:** Milestone 9; may run alongside Android. **Goal:** iOS matches the same product capabilities with its own UI.

- [x] Integrate shared KMP framework into Xcode project; implement native SwiftUI screens/navigation.
- [x] Implement registration/session lifecycle with Keychain-backed storage; note/tag CRUD/filter and indexing states.
- [x] Add one-shot Ask view, error/abstention states and navigation to authorized cited notes; handle iOS app lifecycle and network interruptions.
- [x] Document simulator/device setup and signing/release dependencies without checking in secrets.

**Tests:** iOS simulator UI smoke, common KMP tests, secure storage/expiry tests and contract tests against the same API.

**Exit:** iOS client completes the same core journeys against `/api/v1`; requires macOS/Xcode for an actual verified build (record limitations honestly otherwise).

**Build and regression verification**

`:shared:assembleKnowledgeHubSharedReleaseXCFramework` rebuilt both ARM64 slices. Xcode built and linked the SwiftUI app for the simulator and for a generic iOS device in Release with signing disabled. `:shared:testAndroidHostTest` passed 15 tests, including the OpenAPI contract check. `:shared:iosSimulatorArm64Test --rerun` passed 14, including expiry, revocation and session persistence. `node --env-file-if-exists=.env scripts/verify.mjs ci` passed against PostgreSQL with pgvector, and `pnpm test:e2e` passed both web tests using Opera's Chromium executable. See the [Xcode setup and test commands](../apps/mobile/README.md#xcode).

`xcodebuild test` passed the HTTPS fixture journey on an iPhone 18 Pro simulator running iOS 27.2 (1 passed, 0 skipped). It covered registration, sign-in and sign-out, Keychain-backed restoration after process relaunch, note CRUD, tag CRUD and assignment, filtering, ready indexing and reindexing, and Ask failure, abstention and citation navigation. Draft recovery after backgrounding was observed in an earlier run. That interaction was removed from the repeatable smoke because XCTest intermittently blocked on a simulator animation notification. Physical-device checks, explicit network-disconnect UI testing, and distribution signing remain for Milestone 12.

### Milestone 12 — Mobile parity, security and release gate

**Depends on:** Milestones 10 and 11. **Goal:** Ship reproducible native clients without destabilizing the web app.

- [x] Verify contract parity across web, Android and iOS; no undocumented endpoints or divergent semantics.
- [ ] Run real-device/simulator auth and storage checks, reconnect/error paths, source links, accessibility, and no cross-user leakage.
- [ ] Verify Android/iOS builds, lock dependencies, document signing distribution and privacy behavior, and configure platform CI runners where available.
- [x] Re-run backend/web regression gates after any mobile-driven API changes; record release evidence and remaining risks.

**Tests:** Both native UI smoke suites + KMP shared tests + API/web regression + secure-session tests.

**Exit:** Android and iOS builds and release evidence exist; both deliver notes/tags/Ask parity without offline sync, rich text or unrelated features.

See the [mobile release review](releases/mobile.md) for the repeatable checks,
local results, and remaining distribution and device verification.

## Tracking and cross-cutting quality

For every milestone, record tests **actually executed**, their results, unresolved risks and the next task. Check boxes only after verification. Every behavior change needs corresponding tests; use a real PostgreSQL/pgvector instance for DB integration and deterministic fake AI providers in standard CI. OpenAPI changes require client/contract updates. Never publish secrets or private note data.

Automated pre-tool, post-tool, commit, push and CI checks are defined in [HOOKS.md](./HOOKS.md). Security invariants that require execution—ownership in SQL, CSRF, revision races, source allowlisting—are enforced with the milestone-specific tests above, not regex-based claims. Human approval is still required for material stack/scope, auth-protocol or model-dimension changes, destructive schema actions, and release sign-off.
