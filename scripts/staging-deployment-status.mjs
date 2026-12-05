import { createRequire } from "node:module";
const require = createRequire(
  new URL("../functions/package.json", import.meta.url),
);
const { GoogleAuth } = require("google-auth-library");
const client = await new GoogleAuth({
  scopes: ["https://www.googleapis.com/auth/cloud-platform"],
}).getClient();
for (const [label, url] of [
  [
    "functions",
    "https://cloudfunctions.googleapis.com/v2/projects/banjulway/locations/us-central1/functions",
  ],
  [
    "repositories",
    "https://artifactregistry.googleapis.com/v1/projects/banjulway/locations/us-central1/repositories",
  ],
  [
    "iam",
    "https://cloudresourcemanager.googleapis.com/v1/projects/banjulway:getIamPolicy",
  ],
]) {
  try {
    const r = await client.request({
      url,
      method: label === "iam" ? "POST" : "GET",
      data: label === "iam" ? {} : undefined,
      headers: { "x-goog-user-project": "banjulway" },
    });
    console.log(
      JSON.stringify(
        {
          label,
          data:
            label === "functions"
              ? r.data.functions?.map((f) => ({
                  name: f.name,
                  state: f.state,
                  stateMessages: f.stateMessages,
                  uri: f.serviceConfig?.uri,
                  serviceAccount: f.serviceConfig?.serviceAccountEmail,
                }))
              : label === "iam"
                ? r.data.bindings?.filter((b) =>
                    b.role.includes("serviceAgent"),
                  )
                : r.data.repositories?.map((r) => ({
                    name: r.name,
                    cleanupPolicies: r.cleanupPolicies,
                  })),
        },
        null,
        2,
      ),
    );
  } catch (e) {
    console.log(
      JSON.stringify({
        label,
        status: e.response?.status,
        message: e.response?.data?.error?.message,
      }),
    );
  }
}
