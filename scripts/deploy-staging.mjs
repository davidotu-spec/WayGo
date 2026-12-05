#!/usr/bin/env node
/** Inspect every database and prepare an explicit staging deployment; dry-run by default. */
import { spawnSync } from "node:child_process";
import { writeFileSync, readFileSync } from "node:fs";
import { parseArgs } from "node:util";
const { values } = parseArgs({
  options: {
    project: { type: "string" },
    apply: { type: "boolean", default: false },
    payments: { type: "string", default: "none" },
  },
});
if (values.project !== "banjulway")
  throw new Error(
    "The approved staging target is banjulway. Review the configuration before targeting a different project.",
  );
const cli = new URL("../node_modules/.bin/firebase", import.meta.url).pathname;
const result = spawnSync(
  cli,
  ["firestore:databases:list", "--project", values.project, "--json"],
  { encoding: "utf8" },
);
if (result.status !== 0) {
  console.error(
    "Firebase authentication/database inspection failed. Run firebase login with staging access first.",
  );
  process.exit(1);
}
const json = JSON.parse(result.stdout);
const databases = json.result?.databases || json.result;
if (!Array.isArray(databases) || !databases.length)
  throw new Error("No databases were discovered. Refusing deployment.");
const ids = databases.map((d) => d.name?.split("/").at(-1));
if (ids.some((id) => !id || id.includes("/")))
  throw new Error("Unexpected database identifiers.");
const config = JSON.parse(
  readFileSync(new URL("../firebase.json", import.meta.url), "utf8"),
);
config.firestore = ids.map((database) => ({
  database,
  rules: "firestore.rules",
  indexes: "firestore.indexes.json",
}));
writeFileSync(
  new URL("../firebase.staging.generated.json", import.meta.url),
  JSON.stringify(config, null, 2) + "\n",
);
if (!["none", "stripe", "flutterwave", "both"].includes(values.payments))
  throw new Error("Invalid payment provider selection.");
const envFile = new URL(`../functions/.env.${values.project}`, import.meta.url);
const env = readFileSync(envFile, "utf8").replace(
  /^WAYGO_PAYMENT_PROVIDERS=.*\n?/gm,
  "",
);
if (values.apply)
  writeFileSync(
    envFile,
    env.trimEnd() + `\nWAYGO_PAYMENT_PROVIDERS=${values.payments}\n`,
  );
const selected = ["waygoApi", "paymentReturn"];
if (["stripe", "both"].includes(values.payments))
  selected.push("waygoStripeCheckout", "stripePaymentWebhook");
if (["flutterwave", "both"].includes(values.payments))
  selected.push("waygoFlutterwaveCheckout", "flutterwavePaymentWebhook");
const functions = selected.map((name) => `functions:waygo:${name}`).join(",");
const args = [
  "deploy",
  "--project",
  values.project,
  "--config",
  "firebase.staging.generated.json",
  "--only",
  `firestore,${functions}`,
];
console.log(
  JSON.stringify(
    {
      project: values.project,
      databases: ids,
      payments: values.payments,
      apply: values.apply,
      command: [cli, ...args],
    },
    null,
    2,
  ),
);
if (values.apply) {
  const deployment = spawnSync(cli, args, { stdio: "inherit" });
  process.exit(deployment.status ?? 1);
}
