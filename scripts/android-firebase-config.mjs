#!/usr/bin/env node
import { execFileSync } from 'node:child_process';
import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';
import { parseArgs } from 'node:util';

export function validateAndroidFirebaseConfig(config, packageName, expectedProject) {
  if (!config?.project_info?.project_id || (expectedProject && config.project_info.project_id !== expectedProject))
    throw new Error('Firebase project does not match the requested project.');
  const client = config.client?.find(c => c.client_info?.android_client_info?.package_name === packageName);
  if (!client) throw new Error(`No Firebase Android client matches ${packageName}.`);
  if (!/^1:\d+:android:[a-zA-Z0-9]+$/.test(client.client_info?.mobilesdk_app_id ?? ''))
    throw new Error('The Firebase Android application ID is missing or invalid.');
  if (!client.api_key?.some(k => /^AIza[\w-]{20,}$/.test(k.current_key ?? '')))
    throw new Error('The Firebase Android API key is missing or invalid.');
  if (!client.oauth_client?.some(c => c.client_type === 3 && /^\d+-[\w-]+\.apps\.googleusercontent\.com$/.test(c.client_id ?? '')))
    throw new Error('No Web OAuth client is configured. Enable Google sign-in, register the signing SHA-1/SHA-256, then download the updated google-services.json.');
  return client;
}

async function main() {
  const { values } = parseArgs({ options: {
    project: { type: 'string' }, file: { type: 'string' },
    package: { type: 'string', default: 'com.aistudio.wayGo.kxmpzq' },
    output: { type: 'string', default: fileURLToPath(new URL('../app/google-services.json', import.meta.url)) },
  }});
  if (values.file) {
    if (!existsSync(values.file)) throw new Error("Missing app/google-services.json. Download the Android SDK configuration, or run: node scripts/android-firebase-config.mjs --project=banjulway");
    validateAndroidFirebaseConfig(JSON.parse(readFileSync(values.file, 'utf8')), values.package, values.project);
    console.log('Android Firebase and Google OAuth configuration passed validation.');
    return;
  }
  if (!values.project) throw new Error('Supply --project=<Firebase project ID>, or --file=<google-services.json> to validate a local file.');
  let token;
  try { token = execFileSync('gcloud', ['auth', 'application-default', 'print-access-token'], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }).trim(); }
  catch { throw new Error('Google authorization is unavailable. Run gcloud auth application-default login, then retry.'); }
  async function api(path) {
    const response = await fetch(`https://firebase.googleapis.com/v1beta1/${path}`, { headers: { Authorization: `Bearer ${token}` }, signal: AbortSignal.timeout(30000) });
    if (!response.ok) throw new Error(`Firebase configuration request failed (${response.status}). Check project access and Firebase Management API availability.`);
    return response.json();
  }
  let pageToken, apps = [];
  do {
    const page = await api(`projects/${encodeURIComponent(values.project)}/androidApps?pageSize=100${pageToken ? `&pageToken=${encodeURIComponent(pageToken)}` : ''}`);
    apps.push(...(page.apps ?? [])); pageToken = page.nextPageToken;
  } while (pageToken);
  const app = apps.find(app => app.packageName === values.package);
  if (!app) throw new Error(`Register Android package ${values.package} in the selected Firebase project first.`);
  const sdk = await api(`projects/${encodeURIComponent(values.project)}/androidApps/${encodeURIComponent(app.appId)}/config`);
  const text = Buffer.from(sdk.configFileContents, 'base64').toString('utf8');
  validateAndroidFirebaseConfig(JSON.parse(text), values.package, values.project);
  writeFileSync(resolve(values.output), text, { mode: 0o600 });
  console.log(`Saved validated Android Firebase configuration for ${values.project} to ${resolve(values.output)}. No credentials were printed.`);
}
if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch(error => { console.error(error.message); process.exitCode = 1; });
}
