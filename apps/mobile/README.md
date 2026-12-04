# Knowledge Hub mobile

The `:shared` Kotlin Multiplatform module builds an Android library and a
static iOS framework. Open the [versioned v1 OpenAPI contract](../../docs/api/v1.openapi.json)
when adding shared networking and DTOs.

## Prerequisites

- JDK 25 and the checked-in Gradle wrapper
- Android Studio with Android SDK Platform 37.0. Set `ANDROID_HOME` or let
  Android Studio generate a local `local.properties`.
- Apple Silicon macOS with Xcode selected as the active developer directory and
  its iOS SDK installed. The framework targets ARM64 devices and ARM64 simulators.

Run the commands below from `apps/mobile`.

The Android app and shared module commit Gradle dependency locks for the
release, lint, and test configurations. When changing a dependency, run the
Gradle commands in the [mobile workflow](../../.github/workflows/mobile.yml)
with `--write-locks` on a Mac with both SDKs installed and review the lockfile
diff. The SwiftUI project uses the locally built XCFramework and Apple SDKs.

## Android Studio

Open `apps/mobile` as a Gradle project and sync. Build the Android AAR with:

```sh
./gradlew :shared:assembleAndroidMain
```

The `:androidApp` module uses Jetpack Compose and Navigation 3. Its ViewModel
holds the session UI, navigation stack, note drafts, and Ask state in memory
across rotation. A fresh process checks the encrypted session with
`/auth/me` and opens Notes. Unsaved note and question text lives in memory.

Use an Android 6.0 (API 23) or newer emulator or device. Configure the API
origin and the exact HTTPS web origin in the server's `WEB_ORIGINS`.
Use `-P` options or set `knowledgeHubApiOrigin` and `knowledgeHubWebOrigin`
in your user Gradle properties for Android Studio. The web origin defaults
to the API origin.

```sh
./gradlew :androidApp:installDebug \
  -PknowledgeHubApiOrigin=https://api.example.test \
  -PknowledgeHubWebOrigin=https://notes.example.test
```

Open Knowledge Hub on the device. For a real deployment, use an HTTPS
endpoint reachable from the device and a certificate trusted by Android.
To connect to a local HTTPS server bound to the development machine, run
`adb reverse tcp:3443 tcp:3443` and configure the API origin as
`https://127.0.0.1:3443`. Its certificate needs a matching IP SAN. For a
disposable local CA, use the debug-only setup below.

Build the unsigned release APK with the deployment origins, then use
Android Studio's **Generate Signed App Bundle or APK** with your release
keystore. Keep signing credentials outside the repository. Use
`:androidApp:bundleRelease` to build an unsigned bundle from Gradle.

```sh
./gradlew :androidApp:assembleRelease \
  -PknowledgeHubApiOrigin=https://api.example.test \
  -PknowledgeHubWebOrigin=https://notes.example.test
```

The APK is under `androidApp/build/outputs/apk/release/`. Release builds
use the platform's normal TLS trust configuration.

## Xcode

The SwiftUI app lives in `iosApp/KnowledgeHub.xcodeproj`. Use Apple Silicon,
Xcode with an iOS simulator runtime, and iOS 17 or later on the destination.
From `apps/mobile`, build the static framework and open the project:

```sh
./gradlew :shared:assembleKnowledgeHubSharedReleaseXCFramework
open iosApp/KnowledgeHub.xcodeproj
```

The `KnowledgeHub` scheme already links the device and simulator slices
from `shared/build/XCFrameworks/release/KnowledgeHubShared.xcframework`.
Rebuild the framework after changes to shared Kotlin. Set
`KNOWLEDGE_HUB_API_ORIGIN` to the HTTPS API origin and
`KNOWLEDGE_HUB_WEB_ORIGIN` to an exact HTTPS entry in the backend's
`WEB_ORIGINS`. Supply origins without a path or trailing slash. Set these
in the app target's build settings or pass them to `xcodebuild`. The app
uses the system TLS trust store and restores its session through Keychain
on launch. Unsaved note drafts remain in memory during backgrounding.

For a physical device, use an HTTPS endpoint reachable from the device and
trusted by iOS. The simulator fixture’s loopback address is local to the Mac
and is unsuitable for a physical device. In **Signing & Capabilities** select
your Apple development team and choose a unique, stable bundle identifier
for your deployment.
Changing the signing identity or app identifier can affect Keychain access.
To prepare a signed release, use **Product → Archive** with the correct
distribution credentials and provisioning. The app does not require
credentials in source control or special Keychain sharing entitlements.

### iOS simulator journey

Follow the PostgreSQL, API build, and certificate steps in
[Live HTTPS parity](#live-https-parity), then start the HTTPS
`browser-server.mjs` fixture described under
[Android instrumented journey](#android-instrumented-journey). It runs the
v1 API and Graphile Worker against disposable PostgreSQL data with
deterministic model responses. Boot a fresh disposable simulator and use its
identifier as `sim_id`. From `apps/mobile`, run:

```sh
xcrun simctl keychain "$sim_id" add-root-cert "$native_smoke/ca.pem"
xcodebuild -project iosApp/KnowledgeHub.xcodeproj -scheme KnowledgeHub \
  -destination "platform=iOS Simulator,id=$sim_id" -parallel-testing-enabled NO \
  KNOWLEDGE_HUB_API_ORIGIN=https://127.0.0.1:3443 \
  KNOWLEDGE_HUB_WEB_ORIGIN=https://native-smoke.example.invalid test
```

The journey is fixture-only. A skipped test does not verify the milestone.
After the test, stop the fixture so it drops the test database, and remove
the disposable simulator to discard its fixture trust and Keychain data.

## Shared API checks

```sh
./gradlew :shared:testAndroidHostTest :shared:iosSimulatorArm64Test
```

The Android host test checks the shared repositories against the checked-in
OpenAPI operations. Both targets run fake API tests for pagination, errors,
retry behavior, and session lifecycle. The transport uses HTTPS, a 15-second
request timeout (160 seconds for Ask), and one retry for GET responses with
status 502, 503, or 504.

Use `createPersistentApi` with the HTTPS API origin and the exact HTTPS
deployment origin allowed by the server's `WEB_ORIGINS`. Android also takes an
application context. Keep one client per API origin and close it when finished.
On launch, call `me()` before opening authenticated screens. This checks the
saved cookie with the API and refreshes the in-memory CSRF token. A 401 means
sign-in is required. A network failure leaves the saved session available to retry.

Android stores the cookie and expiry in an encrypted file under the app's
no-backup directory. iOS stores them in a device-only Keychain item. Both scope
the record to the API origin. The direct `KtorApi` constructor uses an in-memory
session. With an Android emulator or device connected, run the storage check with
`./gradlew :shared:connectedAndroidDeviceTest`.

## Live HTTPS parity

The opt-in smoke tests register a synthetic account, verify Origin and CSRF
rejection, create a note, reopen the client, edit and delete the note, and verify
server revocation after logout. A second account checks that private notes and
tags stay out of list results, guessed note IDs return 404 on read and delete,
and cross-account tag assignment returns 404 without changing the note.
The test clients trust only a disposable CA.

From the repository root, start the local PostgreSQL service, generate the
fixture certificates, and run the [HTTPS fixture](../api/test/mobile-server.mjs).
Use the printed temporary directory in the mobile test terminal. Stop the
fixture with Ctrl-C to drop its test database.

```sh
docker compose -f infra/compose.yaml up -d --wait postgres
pnpm --filter @knowledge-hub/api build
native_smoke=$(mktemp -d)
openssl req -x509 -newkey rsa:2048 -nodes -days 2 -subj '/CN=Knowledge Hub smoke CA' \
  -keyout "$native_smoke/ca.key" -out "$native_smoke/ca.pem"
openssl req -new -newkey rsa:2048 -nodes -subj '/CN=127.0.0.1' \
  -keyout "$native_smoke/server.key" -out "$native_smoke/server.csr"
printf '%s\n' 'subjectAltName=IP:127.0.0.1' 'extendedKeyUsage=serverAuth' > "$native_smoke/server.ext"
openssl x509 -req -in "$native_smoke/server.csr" -CA "$native_smoke/ca.pem" \
  -CAkey "$native_smoke/ca.key" -CAcreateserial -days 2 -extfile "$native_smoke/server.ext" \
  -out "$native_smoke/server.pem"
openssl x509 -in "$native_smoke/ca.pem" -outform DER -out "$native_smoke/ca.der"
printf '%s\n' "$native_smoke"
node --env-file-if-exists=.env apps/api/test/mobile-server.mjs \
  "$native_smoke/server.key" "$native_smoke/server.pem"
```

From `apps/mobile`, set `native_smoke` to that directory. With one Android
emulator or device connected, run:

```sh
adb reverse tcp:3443 tcp:3443
./gradlew :shared:connectedAndroidDeviceTest \
  -PmobileSmokeOrigin=https://127.0.0.1:3443 \
  "-PmobileSmokeCertificate=$(openssl base64 -A -in "$native_smoke/ca.der")"
adb reverse --remove tcp:3443
```

With one iOS simulator booted, compile and run the named Darwin test:

```sh
./gradlew :shared:linkDebugTestIosSimulatorArm64
SIMCTL_CHILD_MOBILE_SMOKE_ORIGIN=https://127.0.0.1:3443 \
SIMCTL_CHILD_MOBILE_SMOKE_CERTIFICATE="$(openssl base64 -A -in "$native_smoke/ca.der")" \
xcrun simctl spawn booted "$PWD/shared/build/bin/iosSimulatorArm64/debugTest/test.kexe" \
  --ktest_filter='*IosLiveApiTest*'
```

The iOS command-line run uses an in-memory test store. For the Keychain check,
use a signed iOS simulator app with its own Keychain access group and
`createPersistentApi`. Trust the fixture CA only on a disposable simulator
with `xcrun simctl keychain <device> add-root-cert "$native_smoke/ca.pem"`.
Register and create a note, terminate and relaunch the app, then call `me()`
to restore the session before reading, editing, and deleting the note and
logging out. Delete the disposable simulator when finished.

See [Milestone 9](../../docs/IMPLEMENTATION_PLAN.md#milestone-9--kmp-shared-foundation-and-api-parity)
for verification results and [ADR-009](../../docs/adr/009-native-session-transport.md)
for the native session design.

## Android instrumented journey

Follow the PostgreSQL, API build, and certificate setup under
[Live HTTPS parity](#live-https-parity). Start this fixture in place of
`mobile-server.mjs`, from the repository root:

```sh
node --env-file-if-exists=.env apps/api/test/browser-server.mjs \
  "$native_smoke/server.key" "$native_smoke/server.pem"
```

This runs the real HTTPS API and Graphile Worker with deterministic model
responses against a disposable database. Use a disposable emulator or
fresh app install for the test. The debug CA configuration requires API 24
or newer. In the terminal with the certificate files,
create a debug manifest and resources in the temporary directory:

```sh
mkdir -p "$native_smoke/res/raw" "$native_smoke/res/xml"
cp "$native_smoke/ca.pem" "$native_smoke/res/raw/fixture_ca.pem"
cat > "$native_smoke/AndroidManifest.xml" <<'EOF'
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:networkSecurityConfig="@xml/fixture_tls" />
</manifest>
EOF
cat > "$native_smoke/res/xml/fixture_tls.xml" <<'EOF'
<network-security-config>
    <domain-config>
        <domain includeSubdomains="false">127.0.0.1</domain>
        <trust-anchors><certificates src="@raw/fixture_ca" /></trust-anchors>
    </domain-config>
</network-security-config>
EOF
```

With a single emulator or device connected, run from `apps/mobile`:

```sh
adb reverse tcp:3443 tcp:3443
./gradlew :androidApp:connectedDebugAndroidTest \
  -PknowledgeHubApiOrigin=https://127.0.0.1:3443 \
  -PknowledgeHubWebOrigin=https://native-smoke.example.invalid \
  "-PknowledgeHubDebugTlsDir=$native_smoke"
adb reverse --remove tcp:3443
```

Stop the fixture with Ctrl-C to drop the disposable database. The test
uses synthetic accounts and runs only with the local fixture API origin.
