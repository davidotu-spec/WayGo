import { existsSync, readFileSync, writeFileSync } from "node:fs";
const dummy =
  "STRIPE_SECRET_KEY=sk_test_emulator_only\nSTRIPE_WEBHOOK_SECRET=whsec_emulator_only\nFLUTTERWAVE_SECRET_KEY=emulator_only\nFLUTTERWAVE_WEBHOOK_HASH=emulator_only\n";
const file = new URL("../functions/.secret.local", import.meta.url);
if (existsSync(file) && readFileSync(file, "utf8") !== dummy)
  throw new Error(
    "Refusing to run tests with non-dummy .secret.local values. Move your local secrets out of the way first.",
  );
writeFileSync(file, dummy, { mode: 0o600 });
const config = new URL("../functions/.env.local", import.meta.url);
const emulatorConfig =
  "FIRESTORE_DATABASE_ID=waygodb\nPAYMENT_RETURN_URL=https://example.invalid/payment-return\nWAYGO_SERVICE_ACCOUNT=waygo-backend@demo-waygo-security.iam.gserviceaccount.com\n";
if (existsSync(config) && readFileSync(config, "utf8") !== emulatorConfig)
  throw new Error(
    "Refusing to overwrite custom Functions emulator configuration.",
  );
writeFileSync(config, emulatorConfig);
