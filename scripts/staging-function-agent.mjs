/** Restore only the standard Cloud Functions service-agent grant in approved staging. */
import { createRequire } from "node:module";
const require = createRequire(
  new URL("../functions/package.json", import.meta.url),
);
const { GoogleAuth } = require("google-auth-library");
const client = await new GoogleAuth({
  scopes: ["https://www.googleapis.com/auth/cloud-platform"],
}).getClient();
const project = "banjulway",
  number = "70054013320";
const member = `serviceAccount:service-${number}@gcf-admin-robot.iam.gserviceaccount.com`;
const role = "roles/cloudfunctions.serviceAgent";
async function call(url, data) {
  return (
    await client.request({
      url,
      method: "POST",
      data,
      headers: { "x-goog-user-project": project },
    })
  ).data;
}
const policyUrl = `https://cloudresourcemanager.googleapis.com/v1/projects/${project}`;
try {
  const policy = await call(`${policyUrl}:getIamPolicy`, {
    options: { requestedPolicyVersion: 3 },
  });
  const grants = [{ member, role }];
  // This persistent project-level grant requires the user's explicit approval.
  if (process.argv.includes("--approve-build-account"))
    grants.push({
      member: `serviceAccount:${number}-compute@developer.gserviceaccount.com`,
      role: "roles/run.builder",
    });
  let changed = false;
  for (const grant of grants) {
    const exists = policy.bindings?.some(
      (b) =>
        b.role === grant.role &&
        !b.condition &&
        b.members?.includes(grant.member),
    );
    console.log(
      JSON.stringify({
        project,
        ...grant,
        exists,
        apply: process.argv.includes("--apply"),
      }),
    );
    if (!exists) {
      changed = true;
      const binding = policy.bindings?.find(
        (b) => b.role === grant.role && !b.condition,
      );
      if (binding) binding.members.push(grant.member);
      else
        (policy.bindings ||= []).push({
          role: grant.role,
          members: [grant.member],
        });
    }
  }
  if (changed && process.argv.includes("--apply")) {
    await call(
      `https://serviceusage.googleapis.com/v1beta1/projects/${number}/services/cloudfunctions.googleapis.com:generateServiceIdentity`,
      {},
    );
    await call(`${policyUrl}:setIamPolicy`, { policy });
    console.log(
      "Restored approved function build permissions; runtime account permissions unchanged.",
    );
  }
} catch (e) {
  console.error(
    JSON.stringify({
      status: e.response?.status,
      message:
        e.response?.data?.error?.message || "Service-agent repair failed",
    }),
  );
  process.exitCode = 1;
}
