/** Explicit, staging-only HTTP transport IAM preview. Backend Auth/App Check remain enforced. */
import { createRequire } from "node:module";
const require = createRequire(
  new URL("../functions/package.json", import.meta.url),
);
const { GoogleAuth } = require("google-auth-library");
const client = await new GoogleAuth({
  scopes: ["https://www.googleapis.com/auth/cloud-platform"],
}).getClient();
const apply = process.argv.includes("--apply");
if (apply && !process.argv.includes("--approve-public-endpoints"))
  throw new Error(
    "Explicit approval of both staging endpoint bindings is required.",
  );
for (const name of ["waygoapi", "paymentreturn"]) {
  const base = `https://run.googleapis.com/v2/projects/banjulway/locations/us-central1/services/${name}`;
  try {
    const headers = { "x-goog-user-project": "banjulway" };
    const policy = (
      await client.request({ url: base + ":getIamPolicy", headers })
    ).data;
    policy.bindings ||= [];
    let binding = policy.bindings.find(
      (b) => b.role === "roles/run.invoker" && !b.condition,
    );
    const exists = binding?.members?.includes("allUsers") || false;
    console.log(
      JSON.stringify({
        project: "banjulway",
        service: name,
        role: "roles/run.invoker",
        member: "allUsers",
        exists,
        apply,
      }),
    );
    if (apply && !exists) {
      if (!binding) {
        binding = { role: "roles/run.invoker", members: [] };
        policy.bindings.push(binding);
      }
      binding.members.push("allUsers");
      await client.request({
        url: base + ":setIamPolicy",
        method: "POST",
        data: { policy },
        headers,
      });
    }
  } catch (error) {
    console.error(
      JSON.stringify({
        service: name,
        status: error.response?.status,
        message:
          error.response?.data?.error?.message ||
          "Endpoint access inspection failed",
      }),
    );
    process.exitCode = 1;
  }
}
