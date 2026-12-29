import { test } from 'node:test';
import assert from 'node:assert/strict';
import { validateAndroidFirebaseConfig } from '../android-firebase-config.mjs';
const pkg = 'com.aistudio.wayGo.kxmpzq';
const config = () => ({ project_info: { project_id: 'test-project' }, client: [{
  client_info: { mobilesdk_app_id: '1:123456789:android:abcdef1234', android_client_info: { package_name: pkg } },
  api_key: [{ current_key: 'AIza' + 'x'.repeat(35) }],
  oauth_client: [{ client_type: 3, client_id: '123456789-testfixture.apps.googleusercontent.com' }],
}] });
test('accepts the matching Android and Web OAuth configuration', () => assert.ok(validateAndroidFirebaseConfig(config(), pkg, 'test-project')));
test('rejects a Firebase config belonging to another project', () => assert.throws(() => validateAndroidFirebaseConfig(config(), pkg, 'other'), /project/));
test('rejects a config belonging to another package', () => assert.throws(() => validateAndroidFirebaseConfig(config(), 'another.package'), /matches/));
test('rejects missing app ID and API key', () => {
  const c = config(); c.client[0].client_info.mobilesdk_app_id = '';
  assert.throws(() => validateAndroidFirebaseConfig(c, pkg), /application ID/);
  c.client[0].client_info.mobilesdk_app_id = '1:123456789:android:abcdef1234'; c.client[0].api_key = [];
  assert.throws(() => validateAndroidFirebaseConfig(c, pkg), /API key/);
});
test('Android OAuth ID cannot substitute for required Web OAuth ID', () => {
  const c = config(); c.client[0].oauth_client[0].client_type = 1;
  assert.throws(() => validateAndroidFirebaseConfig(c, pkg), /Web OAuth/);
});
