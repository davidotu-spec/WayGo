# Driver workspace

The Android Driver section has four destinations: Overview, Trips, Earnings, and Account. Overview keeps one availability action, nearby requests, and the current ride together. Trips contains the signed-in driver's recorded history. Earnings shows completed trip fares before fees; it does not represent a withdrawable balance.

Only the authenticated driver's matching profile is displayed. Missing profiles prompt a reload. Pending, rejected, or unverified drivers cannot go online through the workspace. Going online requests a recent device location and waits for the backend to accept the update. Ride acceptance and transitions also wait for backend confirmation. The pickup PIN must be entered by the driver from the passenger; the stored model PIN is never displayed.

The redesign removes demo identities, simulated demand/subscriptions, fabricated payout feedback, and duplicate operational controls from the Driver screen. Navigation opens the installed maps application with the ride coordinates. Messaging uses the existing authenticated ride chat.

## Validation

Validation on 13 December 2026 passed all 61 unit/UI tests, release Kotlin compilation, and debug APK assembly. The build used a matching temporary source copy because the Desktop project cache encountered a file-read problem.

`DriverDashboardTest` covers identity isolation, completed fare calculation, approval restrictions, disabled acceptance while busy, typed PIN entry without exposing the stored PIN, completion confirmation, and navigation between destinations. Robolectric native graphics generate the fixture previews in `docs/images/driver-overview.png` and `docs/images/driver-active-ride.png`.

Before release, exercise verified driver sign-in, location permission denial/recovery, online/offline confirmation, dispatch acceptance races, wrong/right pickup PIN, chat, navigation, and completion on an emulator or Android device against staging. Rendering tests do not validate real GPS, push delivery, or Firebase sign-in. Supply the appropriate ignored `app/google-services.json` locally; it is not committed.
