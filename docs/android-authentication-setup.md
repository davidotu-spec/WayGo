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

Run `./gradlew signingReport` to identify the certificate used by the build; reporting the release variant requires its release-keystore configuration. You can also inspect the built debug APK directly with the Android SDK tool: `apksigner verify --print-certs app/build/outputs/apk/debug/app-debug.apk`. Enable the existing Firebase App Check debug provider on a designated debug emulator/device and register its debug token privately in the staging Firebase console; do not disable App Check enforcement. The callable backend uses the `us-central1` region and the staging database remains `waygodb`.

Verify email sign-in and repeat a failed attempt in both portals. Verify email verification and password reset. Test Google cancellation and account selection. Existing approved drivers should sign in without submitting a new application; new drivers choose “Apply as a new driver” and remain blocked until server approval. Confirm a Passenger account cannot open Driver Fleet and vice versa.

Authentication uses the backend's verified account role. Missing configuration never creates a local identity or bypasses authentication. A successful compile or UI regression test does not establish that providers, certificate fingerprints, App Check, or sign-in work against the live project.

References: [Firebase Android setup](https://firebase.google.com/docs/android/setup), [Google sign-in setup](https://firebase.google.com/docs/auth/android/google-signin), [Firebase Android troubleshooting](https://firebase.google.com/docs/android/troubleshooting-faq).

## Verified in this workspace

The correct `banjulway` Android SDK configuration was restored locally and a signed debug APK built successfully. Email/Password, Google and phone providers are enabled. The APK signing certificate SHA-1 and SHA-256 match the registered staging certificates. A live email sign-in test succeeded, an incorrect password was rejected, and the exact temporary test account was deleted. All 66 Android tests and five configuration tests passed. Interactive Google selection and full device sign-in still require a connected Android device or a Google Play-enabled emulator.

## Email login for an account created with Google

A Google-created Firebase user may have no password provider. Its Google/Gmail password is not automatically a WayGo email-login password. Continue with Google, or choose **Set or reset password**, open Firebase's secure email link, choose a WayGo password, and then use email login. Do not create a second account to recover an existing identity.

The app uses the same public credential error for an incorrect password and an unregistered email. Network errors, throttling, disabled accounts and configuration errors receive separate safe guidance. Password-recovery acknowledgements do not reveal whether an address exists. Error logs contain only normalized error codes, not email addresses, passwords, tokens or raw server messages.

A staging test with a disposable Google-provider fixture verified that a password-setup link enables email login on the same UID and cannot be reused. No customer account or password was changed, and the test did not send email. Firebase changed the fixture's provider list to password when recovery completed; this recovery flow does not promise that every previous sign-in provider remains linked. To support multiple providers together, use Firebase's authenticated [account-linking flow](https://firebase.google.com/docs/auth/android/account-linking).

The latest merge had also restored password trimming, client-selected roles, typed verification-code bypasses and unresolved merge sections. The email-login changes restore server-confirmed sessions and Firebase email verification, preserve exact passwords, and resolve the build blockers. Phone authentication uses Firebase verification rather than local test-code fallbacks.
