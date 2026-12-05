# WayGo secure backend

The Android app uses Firebase callable functions in `us-central1`. Authentication tokens are verified for revocation/disabled users, roles are read from the live Firebase Auth user, and App Check is enforced outside the local emulator. The runtime uses a dedicated service account rather than Project Editor.

## Data and authorization

- `waygoApi`: account/session information, fare quotes, bookings, atomic driver acceptance, allowed lifecycle transitions, driver applications/review, location updates/discovery, ratings, chat, and payment status.
- `waygoStripeCheckout` and `waygoFlutterwaveCheckout`: separate merchant-secret scopes. They accept a ride ID, never a client-selected amount.
- `stripePaymentWebhook` and `flutterwavePaymentWebhook`: authenticated provider events, exact amount/currency/reference checks, transaction receipts, and idempotent settlement.
- `paymentReturn`: static informational page. It never authorizes payment.

The canonical ride lives in `ride_requests`; the server maintains compatibility mirrors and completed history. Ride creation requires a confirmed current server fare. One passenger can have only one active ride and cannot book another digital ride until the previous one is settled. Driver acceptance is transactional and requires an approved driver, matching vehicle, recent location and availability. Trip PINs are private passenger documents, not visible to drivers.

Full telemetry remains private. Approved drivers receive a rounded, identity-free dispatch projection; nearby passengers receive rounded, contact-free driver projections. An active ride's passenger can obtain that assigned driver's precise position. Query results are bounded to 100 records; use a geospatial index/pagination strategy before a large-fleet rollout. Polling runs every five seconds while the app is active and stops across identity changes.

`configuration/pricing` is privileged server configuration. The staging rate card in this folder was selected by the user on 5 December 2026. It uses direct-distance estimates, rounds fares to 5 GMD and includes no surge, time charge, or currency conversion. The Android app obtains and confirms the actual quote before booking. Do not treat a local UI estimate as settlement authority.

## Local verification

```sh
npm ci --ignore-scripts
npm ci --prefix functions --ignore-scripts
npm run test:security
```

Run from the repository root. Tests use `demo-waygo-security` only. The pretest script creates dummy emulator secrets and refuses to overwrite real local secrets. The backend and callable transport tests use a named `waygodb` emulator database; the rules tests independently load the same policy into a test database. No merchant APIs or real SMS/email deliveries are invoked.

## Staging target

The user selected Firebase project `banjulway` (number `70054013320`). Discovery found **only `waygodb`**, with no default database. Android registration `1:70054013320:android:e3a90846ecbd66338f323d` matches package `com.aistudio.wayGo.kxmpzq`. Client and server must both use `waygodb`; there is no fallback or dual-database mirroring.

Google sign-in, phone/email providers, billing and Play Integrity registration were inspected. Download the actual Android SDK configuration locally with Firebase CLI; it is excluded from Git. Keep release signing keys outside the repository. Debug App Check tokens must be registered for the test device; release builds use Play Integrity. Real-device Google/phone sign-in still needs acceptance testing with the app's registered signing certificate.

Create `functions/.env.banjulway` locally (not committed):

```properties
FIRESTORE_DATABASE_ID=waygodb
WAYGO_SERVICE_ACCOUNT=waygo-backend@banjulway.iam.gserviceaccount.com
PAYMENT_RETURN_URL=https://us-central1-banjulway.cloudfunctions.net/paymentReturn
```

Operator tools use application-default credentials. Scope quota to this project rather than an unrelated global ADC quota project:

```sh
export GOOGLE_CLOUD_QUOTA_PROJECT=banjulway
# Reauthenticate only when credentials expire:
gcloud auth application-default login
```

Prepare/inspect before applying:

```sh
node scripts/staging-preflight.mjs
node scripts/enable-staging-services.mjs
node scripts/staging-runtime.mjs
node scripts/firebase-admin.mjs --project banjulway --database waygodb --operation inspect
node scripts/deploy-staging.mjs --project banjulway
```

The `--apply` flag executes the reviewed service/runtime/deployment changes. Runtime permissions are `roles/datastore.user` plus a custom role containing only `firebaseauth.users.get` and `firebaseauth.users.update`. No service-account key is created. Existing project policy bindings and etags are preserved.

After rules/backend deployment, provision the approved cash-only staging rate card:

```sh
node scripts/firebase-admin.mjs --project banjulway --database waygodb --operation seed-pricing \
  --pricing functions/pricing.staging.example.json --apply --acknowledge-project banjulway
```

A bootstrap application ADMIN must be an explicitly selected verified Firebase Auth UID. Do not infer it from a domain/name or provision all old drivers automatically:

```sh
node scripts/firebase-admin.mjs --project banjulway --database waygodb --operation grant-role --uid VERIFIED_UID --role ADMIN
# Add --apply --acknowledge-project banjulway after reviewing that exact identity.
```

Drivers submit PENDING applications; an authorized administrator reviews them. Approval revokes old refresh tokens so drivers must sign in again. There is no public administrator-registration endpoint or master passkey.

## Merchant configuration

Cash-only staging does not deploy checkout/webhook endpoints or enable digital booking methods. The deployment script persists `WAYGO_PAYMENT_PROVIDERS=none` in the ignored staging environment file, so disabled providers are absent from function discovery and require no secrets. Selecting a provider through `--payments` enables only that provider’s exports and secret bindings. Configure merchant **test** secrets directly in Firebase Secret Manager, never in chat, Git or the APK:

```sh
firebase functions:secrets:set STRIPE_SECRET_KEY --project banjulway
firebase functions:secrets:set STRIPE_WEBHOOK_SECRET --project banjulway
firebase functions:secrets:set FLUTTERWAVE_SECRET_KEY --project banjulway
firebase functions:secrets:set FLUTTERWAVE_WEBHOOK_HASH --project banjulway
```

Configure only the provider you use. Deploy with `node scripts/deploy-staging.mjs --project banjulway --payments stripe|flutterwave|both --apply`, register the corresponding webhook URL in the provider dashboard, and prove a sandbox payment before enabling that provider in `configuration/pricing.paymentMethods`. Stripe must support GMD for the actual merchant account; the server never silently converts to USD. Flutterwave uses the v3 `verif-hash` and independently verifies transaction details through its server API.

Removing a key from source does not revoke it or remove it from Git history/distributed APKs. The merchant account owner must revoke/rotate exposed credentials in the provider dashboard. Old card linking, automatic card debits, fabricated payouts/tips and simulated scheduled dispatch are not substitutes for verified merchant services and remain unavailable.

## Legacy migration

Seven legacy collection counts in `waygodb` were zero at inspection, so no existing records needed migration there. For another database or later imported data, take an export first and use the dry-run tools. Explicitly map old IDs or document paths to verified Firebase UIDs; ambiguity/collisions block application.

```sh
node scripts/firebase-admin.mjs --project banjulway --database waygodb --operation plan-migration \
  --mapping /private/path/reviewed-identities.json --plan /private/path/waygo.migration-plan.json
node scripts/firebase-admin.mjs --project banjulway --database waygodb --operation apply-plan \
  --plan /private/path/waygo.migration-plan.json
```

Only after reviewing the plan, add `--apply --acknowledge-project banjulway`. Each document is hash-checked, archived privately and recorded in a resumable ledger. Old ride states/payments become `LEGACY_REVIEW`/`requires_review`; old PINs are removed; profile roles are discarded; driver approvals return to PENDING; stale GPS is not republished. Publicly writable historical records must never become trusted payable rides automatically.

## Observed staging deployment status (5 December 2026)

Rules/indexes and the selected cash-only fare card are applied to `banjulway/waygodb`. Both core functions failed to build because the build account `70054013320-compute@developer.gserviceaccount.com` lacks source-read/build permissions. The runtime account is separate. The standard Cloud Functions service-agent role was restored; the proposed `roles/run.builder` project grant to the build account was rejected by automatic approval review and was not applied.

After explicit user approval of that exact principal, role and project, the prepared change is:

```sh
node scripts/staging-function-agent.mjs --approve-build-account # preview
node scripts/staging-function-agent.mjs --approve-build-account --apply
node scripts/deploy-staging.mjs --project banjulway --apply
node scripts/staging-deployment-status.mjs
```

Once both functions are ACTIVE, `node scripts/staging-smoke.mjs --apply` checks real Firebase sign-in/App Check, the approved quote, denied administrator impersonation and denied direct ride writes. It creates and removes one temporary verified test user and one App Check debug token; it never creates rides, messages or payments. That live smoke has not yet been run successfully. This does not replace real Android device checks or full ride-flow QA.
