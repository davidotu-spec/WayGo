# Passenger and Driver Fleet authentication

Both portals use the same Firebase Android application, package `com.aistudio.wayGo.kxmpzq`. An APK built without its Firebase resources cannot use email, phone, or Google authentication. Google also needs a Web OAuth client ID in the Android SDK configuration.

## Restore the local staging configuration

1. Sign in with an account that can access `banjulway`: `gcloud auth application-default login`.
2. Run `node scripts/android-firebase-config.mjs --project=banjulway`. This downloads the registered Android app configuration to the ignored `app/google-services.json`. It rejects another package/project or a missing Web OAuth client. It does not create projects, accounts, credentials, or change sign-in providers.
3. In Firebase Console for the same project, confirm Email/Password and Google are enabled under Authentication > Sign-in method. Register the debug signing certificate SHA-1/SHA-256 under Project settings > Your apps. Register release/Play App Signing fingerprints separately for distributed builds. Download an updated SDK configuration after changing Google sign-in settings.
4. Validate a manually downloaded file with `node scripts/android-firebase-config.mjs --file=app/google-services.json --project=banjulway`.
5. Sync Android Studio, rebuild and reinstall the app. Use an emulator image with Google Play services for Google account sign-in.

The SDK configuration contains public app identifiers, not a service-account key. Keep the file ignored to prevent accidentally switching environments. Do not place service-account credentials in the Android app. `.env` is not a replacement for `google-services.json`.

Packaging now validates configuration before producing an installable APK or app bundle. Unit tests and Kotlin compilation remain available without live configuration. These tests never authenticate to a real Firebase project.

## Verify staging

Run `./gradlew signingReport` to identify the certificate used by the build. Enable the existing Firebase App Check debug provider on a designated debug emulator/device and register its debug token privately in the staging Firebase console; do not disable App Check enforcement. The callable backend uses the `us-central1` region and the staging database remains `waygodb`.

Verify email sign-in and repeat a failed attempt in both portals. Verify email verification and password reset. Test Google cancellation and account selection. Existing approved drivers should sign in without submitting a new application; new drivers choose “Apply as a new driver” and remain blocked until server approval. Confirm a Passenger account cannot open Driver Fleet and vice versa.

Authentication uses the backend's verified account role. Missing configuration never creates a local identity or bypasses authentication. A successful compile or UI regression test does not establish that providers, certificate fingerprints, App Check, or sign-in work against the live project.

References: [Firebase Android setup](https://firebase.google.com/docs/android/setup), [Google sign-in setup](https://firebase.google.com/docs/auth/android/google-signin), [Firebase Android troubleshooting](https://firebase.google.com/docs/android/troubleshooting-faq).
