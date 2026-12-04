# Mobile release review

**Status** · Maintainer release approval is pending.

## Local verification

| Check | Result |
|---|---|
| `node --env-file-if-exists=.env scripts/verify.mjs ci` | Passed install, lint, typecheck, unit tests, PostgreSQL/pgvector integration, and builds. API tests covered the OpenAPI snapshot, session expiration and revocation, account isolation including Ask, and citation validation. |
| `pnpm test:e2e` with Opera's Chromium executable | Both browser tests passed, including CRUD with model unavailability and Ask error recovery and citation navigation. |
| `:shared:testAndroidHostTest` and `:shared:iosSimulatorArm64Test` | 15 Android host and 14 iOS simulator tests passed, including native expiry, revocation, and recovery after a simulated transport failure during session restore. |
| `:androidApp:connectedDebugAndroidTest` and `:shared:connectedAndroidDeviceTest` | One Compose journey and 16 shared tests passed on the Android 17 emulator without skips. The HTTPS fixture covered encrypted session restoration, Keystore persistence, account isolation, CRUD, and Ask source navigation. |
| Darwin `IosLiveApiTest.liveHttpsParity` | Passed on an iOS 27.2 simulator against the same HTTPS fixture, covering two-account isolation, Origin and CSRF rejection, and logout revocation with the in-memory store. |
| `xcodebuild test` | One SwiftUI HTTPS journey passed with zero skips on an iPhone 18 Pro simulator running iOS 27.2. It covered Keychain-backed session restore after relaunch, the note editor's accessibility label, notes and tags, indexing, Ask error and abstention, and citation navigation. Earlier attempts hit a delayed system password-save prompt. The test now dismisses it before editing the body. |
| `:androidApp:assembleRelease`, `:androidApp:lintDebug`, and `:shared:assembleKnowledgeHubSharedReleaseXCFramework` | Passed. The unsigned Android APK excluded fixture trust resources. Xcode 27.2 built the generic iOS Release target with signing disabled. |

The Android release, lint, test APK builds, and both shared suites and
framework slices also passed a second offline Gradle run using the
generated lockfiles. The local Kotlin/Native linker emitted cache warnings
and completed the build.

## Contract and privacy

Android and iOS share the Kotlin client and use the same v1 operations as
the web client. The Android host contract test checks all 16 user-facing
operations against the checked-in OpenAPI snapshot. Backend integration
compares that snapshot to the running API. The web and native smoke suites
exercise registration, session restoration, notes and tags, indexing, and
Ask with source navigation.

The native apps send account and note data over HTTPS to the configured
Knowledge Hub backend. Questions and note excerpts used for inference go
to that backend's configured AI runtime. The app persists its opaque
session cookie and expiry in Android's Keystore-encrypted no-backup
storage or iOS's device-only Keychain. Both apps refresh the in-memory
CSRF token through the API. Unsaved note and question text stays in memory.
Review the deployed backend and inference configuration along with these
client behaviors when completing the stores' privacy disclosures.

## Release procedure

The hosted jobs, physical-device network interruption and screen reader
checks, and signed distribution builds are still open.

1. Run [Guardrails](../../.github/workflows/guardrails.yml) and
   [Mobile](../../.github/workflows/mobile.yml) for the candidate commit.
   Mobile CI builds unsigned apps and runs shared tests. Use the
   [mobile guide](../../apps/mobile/README.md) to run the fixture-backed
   Android and iOS UI smokes and the native HTTPS checks.
2. Build for the deployment's HTTPS API origin and the exact web origin
   allowed by the API. Use the Android Studio signed App Bundle flow and
   the iOS Xcode Archive flow described in the mobile guide. Keep signing
   material in the platform's signing tools.
3. Install signed candidates on physical Android and iOS devices. Confirm
   session restore after relaunch and logout after sign-in. Disconnect
   networking during a session restore and a note save, then reconnect
   and verify recovery, draft preservation, and that retries do not
   duplicate notes. Open a cited note using TalkBack or VoiceOver and
   check reading order, labels, focus, and larger text through the main
   journeys.
4. Record the candidate commit, hosted CI runs, device OS versions,
   signed-build identifiers, device results, and remaining limitations
   here. Obtain maintainer approval before distribution.
