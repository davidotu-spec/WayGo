# Update WayGo in Android Studio

Version 26.0 (version code 26) identifies the merged passenger and driver interface updates. Passenger navigation has Ride and Account; Driver Fleet navigation has Fleet and Account. Passenger trip activity is inside Account.

After the version-update PR is merged, open the intended project folder in Android Studio and update main:

```sh
git switch main && git pull --ff-only origin main
```

Sync Gradle, select the app run configuration and the intended device, then click Run. Pulling source files does not install an APK on a device. Check Android Settings > Apps > WayGo > App info for version 26.0 after installation. Preserve local changes before switching branches.

For a terminal build and update, with Android SDK platform-tools available and one authorized device connected:

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The replacement APK must use the same signing certificate as the installed app. The `-r` option updates the existing installation without requesting removal of its data. If signing differs, stop and resolve signing rather than uninstalling or clearing app data.
