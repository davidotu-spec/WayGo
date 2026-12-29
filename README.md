# WayGo

WayGo is an Android application built with Kotlin and Firebase.

## 📁 Project Structure

```text
WayGo/
├── app/                     # Main Android application source code & resources
├── assets/                  # Static project assets
├── gradle/                  # Gradle wrapper files and dependency configurations
├── .env.example             # Template for required environment variables
├── build.gradle.kts         # Top-level Kotlin DSL Gradle build configuration
├── firebase.json            # Firebase project configuration
├── firestore.indexes.json   # Cloud Firestore composite index definitions
├── firestore.rules          # Cloud Firestore security rules
├── gradle.properties        # Project-wide Gradle settings
├── metadata.json            # Project metadata
└── settings.gradle.kts      # Gradle module and repository settings
Tech Stack
Platform: Android

Language / Build System: Kotlin (build.gradle.kts, settings.gradle.kts)

Backend & Database: Firebase & Cloud Firestore (firebase.json, firestore.rules, firestore.indexes.json)

🚀 Getting Started
Prerequisites
Android Studio (latest stable version recommended)

JDK 17 or higher

A configured Firebase project

Installation & Setup
Clone the repository

Bash
git clone [https://github.com/davidotu-spec/WayGo.git](https://github.com/davidotu-spec/WayGo.git)
cd WayGo
Configure Environment Variables
Copy the example environment file and populate it with your project's keys/credentials:

Bash
cp .env.example .env
Firebase Setup

Restore and validate the correct Android SDK configuration before building an APK:

```sh
gcloud auth application-default login
node scripts/android-firebase-config.mjs --project=banjulway
```

See [Passenger and Driver Fleet authentication setup](docs/android-authentication-setup.md) for provider, signing-certificate, App Check and emulator checks. A missing or incomplete configuration now blocks packaging instead of shipping a broken sign-in screen.

Deploy your Firestore rules and indexes if needed using the Firebase CLI:

Bash
firebase deploy --only firestore
Build and Run

Open the project in Android Studio.

Sync the Gradle files and run the app on an emulator or physical Android device.

📄 License
This project is open source and available under the MIT License.

## Security

See [SECURITY_REVIEW.md](SECURITY_REVIEW.md) for the source review, test results,
production rollout requirements, and functionality restricted pending a trusted backend.
Run `npm ci --ignore-scripts && npm run test:security` to verify Firestore access rules locally.

## Backend and staging

The app now uses authenticated Firebase functions for bookings, assignment, ride state,
chat and payments. See [functions/README.md](functions/README.md) for local tests,
`banjulway` / `waygodb` staging setup, service-account permissions, and merchant configuration.
The old default-database fallback and simulated dispatch are removed.
