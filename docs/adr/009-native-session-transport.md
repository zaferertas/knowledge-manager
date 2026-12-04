# ADR-009 — Native session transport

Status: Accepted for Milestone 9. Native clients use the existing v1 cookie-backed protocol.

The shared client implements the existing cookie protocol. Its API endpoint and Origin header are configured separately as HTTPS origins. The client accepts the v1 `__Host-kh_session` cookie only on successful registration or login and keeps it scoped to the configured API endpoint. The persistent client saves the cookie credential and expiry under that origin, using Android Keystore AES-GCM with an app-private no-backup file or iOS Keychain with `WhenUnlockedThisDeviceOnly` accessibility. The client keeps the CSRF token in memory and refreshes it with `GET /api/v1/auth/me` when restoring a saved cookie. A protected 401 clears the session that sent the request, and a successful logout clears it after server confirmation.

The [live HTTPS smoke](../../apps/mobile/README.md#live-https-parity) verified the configured Origin and CSRF headers with both target engines. Android exercised Keystore during the live restore and logout flow. A signed iOS simulator app exercised the Keychain store against the same HTTPS fixture, including restoration after process termination and relaunch. Native cookie handling enforces HTTPS and host scope independently of browser flags.

On session expiry or revocation, clear local credentials and return to sign-in. On logout, revoke the server session before reporting successful logout. A network failure leaves revocation unconfirmed and should allow a retry. Validate app restart, logout, revocation, origin and CSRF rejection, and secure storage on both targets. The server continues to enforce ownership through the authenticated principal.

Any future transport change requires a reviewed ADR covering compatibility and revocation, with API and web regression verification.
