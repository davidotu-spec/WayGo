/** Staging-only public transport; Firebase Auth/App Check remain enforced in waygoApi.
 * https://docs.cloud.google.com/run/docs/authenticating/public
 * Organization policies are inspected/enforced by Google and never modified here.
 */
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
    "Explicit approval of both staging public endpoints is required.",
  );
const headers = { "x-goog-user-project": "banjulway" };
for (const name of ["waygoapi", "paymentreturn"]) {
  const base = `https://run.googleapis.com/v2/projects/banjulway/locations/us-central1/services/${name}`;
  try {
    const service = (await client.request({ url: base, headers })).data;
    console.log(
      JSON.stringify({
        project: "banjulway",
        service: name,
        invokerIamDisabled: service.invokerIamDisabled === true,
        apply,
      }),
    );
    if (apply && !service.invokerIamDisabled) {
      // A fresh revision avoids conflict with the immutable Functions-created revision name.
      let operation = (
        await client.request({
          url: base,
          method: "PATCH",
          params: { updateMask: "invokerIamDisabled,template.revision" },
          data: {
            name: service.name,
            etag: service.etag,
            invokerIamDisabled: true,
            template: { revision: `${name}-public-${Date.now().toString(36)}` },
          },
          headers,
        })
      ).data;
      for (let n = 0; !operation.done && n < 60; n++) {
        await new Promise((resolve) => setTimeout(resolve, 1000));
        operation = (
          await client.request({
            url: `https://run.googleapis.com/v2/${operation.name}`,
            headers,
          })
        ).data;
      }
      if (!operation.done || operation.error)
        throw new Error("Endpoint update did not complete successfully.");
    }
  } catch (error) {
    console.error(
      JSON.stringify({
        service: name,
        status: error.response?.status,
        message:
          error.response?.data?.error?.message ||
          "Endpoint access update failed",
      }),
    );
    process.exitCode = 1;
  }
}
