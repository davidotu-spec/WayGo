# WayGo security review — 2 December 2026

Reviewed source baseline: `fbc6974` on `main`. Changes are on `fix/security-access-controls`.

## Findings and remediation

| Severity | Finding | Repository remediation |
| --- | --- | --- |
| Critical | Eight Firestore collections permitted unauthenticated reads and writes, exposing profiles, ride details, driver applications, history and precise GPS data. | Deny by default; require Firebase UID ownership, trip participation or a server-issued ADMIN claim. Restrict full telemetry to the driver and admins. |
| Critical | Admin privileges inferred from email strings; any successful email login enabled the admin portal. Local passkeys and nonempty invitation codes could unlock administrative flows. | Exact Firebase `role` custom claim required; remove email inference, passkeys and client-side admin enrollment. |
| High | Google JWT payloads were decoded without signature or audience verification; unsigned/fabricated credentials could succeed. Offline/OIDC failure paths fabricated authenticated sessions. | Delegate real Google credentials to Firebase; fail closed on authentication errors. Disable email/password forms masquerading as Google identity until Credential Manager is configured. |
| High | Email and phone verification accepted universal master codes; email codes were generated on the client. | Replace email codes with Firebase verification links and refreshed verified state. Disable the incomplete phone flow and remove its committed merge conflict and SMS bypass block. |
| High | Passwords stored in plaintext SharedPreferences and hardcoded demo credentials accepted locally. | Remove local credential authentication/storage; clear the legacy preference file on startup; disable sensitive backup and device transfer. |
| High | Payment secrets embedded in BuildConfig and a hardcoded Flutterwave sandbox merchant secret. Missing Stripe configuration fabricated a successful checkout. | Remove secrets and direct merchant API access from the APK, filter sensitive build properties, and disable payment initiation until a trusted backend exists. |
| High | WebView redirects, including cancellation and untrusted substring matches, called payment-success handlers without verifying funds. | Redirects never authorize payment; payment state must come from a verified server webhook. Disable cleartext traffic and WebView file/content access and mixed content. |
| High | Any signed-in user could read others' chats, spoof senders and change read flags across trips. | Require trip participation, authenticated sender UID, bounded messages and recipient-only read receipts; remove fabricated driver chat messages. |
| Medium | Client-side audit results reported hardcoded security success and displayed an unsafe independent rules copy. | Report deployed policy as unverified and direct maintainers to the canonical rules and emulator tests. |
| Medium | Email codes and personal information sent through multiple public email/form relays; logs included sign-in links and identity diagnostics. | Remove public relays; use Firebase native delivery; remove sign-in-link logging and disable detailed auth diagnostics in release builds. |

## Validation

- Firestore emulator regression suite: 17 tests passed after the final rules changes. Covers anonymous access, owner/participant access, email-based escalation, spoofed ownership/assignment/payment, fare/history tampering, cancellation, profile roles, driver approval, telemetry, chat and ratings.
- Test tooling dependency audit: zero known npm advisories after patched transitive overrides. `package-lock.json` pins the tested dependency graph. Major transitive overrides are scoped to local test tooling and verified by the emulator suite.
- OSV query of 40 explicitly versioned Maven catalog/build entries: no returned advisories. This does **not** cover the full resolved Android transitive dependency graph, all Gradle plugins or vulnerabilities absent from OSV.
- Android `:app:testDebugUnitTest`: build succeeded; all 50 unit tests passed (0 failures, 0 skipped). Existing deprecation warnings remain.
- `git diff --check` passed.

Run tests:

```sh
npm ci --ignore-scripts
npm run test:security
ANDROID_HOME=/path/to/android-sdk ./gradlew :app:testDebugUnitTest
```

The rule tests use only `demo-waygo-security` and a localhost Firestore emulator. Expected denied operations produce PERMISSION_DENIED logs.

## Deployment and remaining work

These are source-code fixes. No production Firebase rules, accounts, payments or deployments were changed. There is no evidence available here to establish whether exploitation or a data breach occurred. Review deployed rules, Cloud Audit Logs (where enabled), Firebase authentication activity, merchant activity and unexpected record changes to investigate actual exposure.

1. Rotate/revoke the exposed Flutterwave sandbox secret and any real merchant/email credentials ever embedded in the APK or committed. Removing current source does not remove credentials from Git history or distributed APKs. Review the affected provider accounts and require password resets where plaintext credentials may have been extracted.
2. Verify the target Firebase project and **every database**, including the named database referenced in `FirestoreManager`. Apply the tested rules in a controlled deployment. The repository's default `firebase.json` targets the default database; explicitly configure named databases as needed. Inspect IAM and Admin SDK services separately: privileged server access bypasses these rules.
3. Provision ADMIN/DRIVER custom claims exclusively using a privileged server. Migrate ownership IDs from email addresses/demo IDs to immutable Firebase UIDs. Backfill `passengerId`/`driverId` on historical records and use participant-constrained queries; unconstrained collection queries will be denied.
4. Implement authenticated server endpoints for dispatch/assignment, lifecycle transitions, authoritative fare calculation and completed trip history. Client-supplied fare fields are untrusted estimates and must never drive settlement. Pending-request access is owner-only; broad driver dispatch feeds need a sanitized backend projection.
5. Implement server-created checkout sessions and verified payment webhooks. Validate expected ride, passenger UID, amount, currency and idempotency before marking a trip paid. Payment buttons currently fail closed; no live payment replacement was invented in this client-only repository.
6. Implement real Google Credential Manager and Firebase phone authentication before re-enabling those entry points. Firebase email/password, email links and configured OIDC remain the supported authentication paths. Existing tests that expected fabricated auth success were updated to assert rejection.
7. Full fleet discovery/assigned-passenger location tracking needs a separate, sanitized and authorized location endpoint/projection. The existing full telemetry collection includes driver personal data and is now private.
8. Local Room demo trip/driver data and simulated operational fallbacks still exist. Treat local balances, trips, dispatch success and ratings as untrusted UI state; production financial/operational truth must be server-owned. Harden remaining Firestore write callbacks that currently report local-only saves as success, and isolate local caches by authenticated UID before production use.

## References

- [Firebase field-level security rules](https://firebase.google.com/docs/firestore/security/rules-fields)
- [Firebase emulator security rule testing](https://firebase.google.com/docs/firestore/security/test-rules-emulator)
- [OSV vulnerability API](https://google.github.io/osv.dev/api/)
