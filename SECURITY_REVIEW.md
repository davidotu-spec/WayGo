# WayGo security remediation — 5 December 2026

The first patch closed public data access, email-based admin escalation, plaintext password caching, master verification codes and fabricated authentication/payment success. Those fixes were merged in PR #1. This continuation adds the trusted backend and replaces the remaining client authority and simulated operational fallbacks.

## Implemented

- Revocation-aware authenticated Firebase functions, live custom-claim roles, App Check and per-action limits.
- Confirmed server fare quotes, single active booking, transactional driver assignment, permitted ride transitions and completed history/commission created by the server.
- Passenger-only trip PIN documents; drivers must submit the actual PIN to begin transit.
- Private full telemetry, sanitized discovery/dispatch and participant-authorized assigned location.
- Provider-separated checkout secrets, exact webhook verification and idempotent settlement; no redirect, stored card label or client amount can mark a ride paid.
- Server-authored chat identity and rate limiting, recipient-only read receipts, and single-use completed-trip ratings.
- Real Google Credential Manager and Firebase phone verification; no hardcoded Apple credentials or local master codes.
- Identity-specific local databases/view-model lifetimes, legacy cache removal, disabled Firestore disk persistence and no seeded demo fleet/balances.
- No simulated driver spawning, GPS movement, chat replies, approval, mileage or payouts. Offline cloud writes report failure. Positive lifecycle authority is tested in the backend, rather than by local simulation.
- Explicit named-database configuration. Live inspection found `banjulway/waygodb`, not `(default)`.
- Dedicated runtime service account and a narrow Auth user lookup/update custom IAM role; no Project Editor role or service-account key.
- Preview-first database discovery, role/pricing provisioning and ownership migration tools. Legacy imports are quarantined from payment and operational authority.
- Patched transitive Guava to `33.7.2-android` for [CVE-2026-102554](https://github.com/google/guava/security/advisories/GHSA-xxph-c9ww-hj94).

## Verification

- 52 Android unit tests passed; debug and release Kotlin compilation succeeded with the real staging Firebase configuration.
- 45 emulator tests passed across callable authentication, token revocation, transactional rides, quotes, payment signatures/settlement, chat, rules, PIN privacy, ownership and legacy migration.
- Resolved Android release runtime graph: 210 Maven artifacts checked against OSV. The original scan found vulnerable transitive Guava; the patched graph returned no matches. Build plugins, native code and vulnerabilities absent from OSV are outside that result.
- Root and backend npm audits: zero known advisories at verification.
- Git diff whitespace and JavaScript syntax checks passed.

## Staging observations and rollout

The user designated `banjulway` as staging. Project number: `70054013320`; database: `waygodb`. Billing, email/phone sign-in, Google provider configuration and Play Integrity registration were verified. The seven legacy collections inspected were empty. No legacy user data was migrated or deleted. Google credentials were refreshed after the initial expired-token failure; operator calls explicitly scope quota to `banjulway`.

The user selected the ride-request form tariffs: CAR 100 GMD + 35/km; TRICYCLE 50 + 20/km; TAXI 80 + 30/km; VAN 150 + 50/km. Staging is cash-only until merchant test credentials and webhooks are configured. The `waygodb` rules/indexes and selected pricing version `staging-form-rates-2026-12-05` were applied. After explicit user approval, `roles/run.builder` was granted to staging build account `70054013320-compute@developer.gserviceaccount.com`. Both core functions built and reached ACTIVE using restricted runtime account `waygo-backend@banjulway.iam.gserviceaccount.com`.

The user approved public reachability for only `us-central1/waygoapi` and `us-central1/paymentreturn`. Google rejected `allUsers` IAM bindings because the effective domain-restricted sharing policy permits only the organization's customer identities. The effective `run.managed.requireInvokerIam` policy was not enforced. Following [Google's documented public-access method](https://docs.cloud.google.com/run/docs/authenticating/public), `invokerIamDisabled=true` was applied only to those two services. No organization policy was modified and no `allUsers` role grant was added. Backend Firebase Auth, revocation checks, App Check and per-action authorization remain enforced. Both settings and the static return page (HTTP 200) were verified.

The live staging smoke completed with exit code 0. It verified anonymous rejection, rejection of valid sign-in without App Check, accepted verified sign-in with App Check, the approved cash tariff, rejected administrator impersonation and direct client ride creation, rejection of an existing token after account disabling, and a complete temporary cash ride through confirmed fare, assignment, private PIN, wrong-PIN rejection, transit, completion, history and rating. The initial successful ride check encountered a transient cleanup connection failure; its remaining fixture accounts, data and debug token were removed. Subsequent complete live runs passed with cleanup. Audit events are retained. These are backend fixture checks, not real-device sign-in or physical rides.

The deployment CLI also reports that the new container image repository lacks a cleanup policy; successful function builds and endpoint behavior were verified independently.
The user confirmed no Android test phone is available. Real-device Google/phone sign-in, App Check, GPS and complete ride-flow QA remain pending; backend fixtures cannot substitute for that test. No merchant functions were deployed.
An installable debug staging APK built successfully. This is for device QA and is not a signed production release.

See [backend and staging instructions](functions/README.md) for exact configuration, deployment commands, IAM permissions, migration safeguards and merchant setup.

## Still requires account/device input

- Revoke/rotate exposed merchant/email credentials through their actual provider accounts. No exposed key was reused to access a provider.
- The user chose to leave application administrator access unassigned until their first staging sign-in. No bootstrap ADMIN claim was granted. After sign-in, explicitly select the verified UID before reviewing driver applications. Cloud IAM permission is not treated as an app ADMIN claim.
- Install a signed staging build and test Google/phone sign-in, App Check and complete ride flows on a real device. Register a debug App Check token for that device or use the configured Play Integrity release setup.
- Configure merchant sandbox secrets/webhook destinations and test settlement before enabling digital booking methods. No live financial transaction was performed.
- Stored-card auto-debit, payouts, tips and scheduled dispatch require their own verified server workflows; the application does not report simulated success for them.
- Validate routing/pricing and scale the bounded discovery queries before a production fleet rollout. This staging implementation is not a declaration that production is ready.

This source review and staging work cannot establish whether a breach happened. Investigating actual exposure requires relevant Cloud Audit Logs, Firebase Auth activity and merchant records. No other Firebase project was deployed to.
