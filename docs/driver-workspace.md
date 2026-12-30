# Driver Fleet and Account

The Android Driver section has two destinations: Fleet and Account. Fleet keeps availability, nearby requests and the current ride together, with compact completed-ride and recorded-fare totals. Account contains profile contact details, vehicle/approval information, trip history and recorded fares, email password options, theme controls, Android location settings, refresh and confirmed sign-out.

The separate Trips and Earnings tabs, repeated recent-history list, decorative fare chart, duplicate account shortcut and duplicate section-switch button were removed. The header retains one section switch; Account retains one sign-out action. Colors and surfaces follow the app’s light/dark theme. Recorded fares are completed trip totals before fees, not a wallet balance or payout. Historical trip references are visible; pickup PINs are not.

Only the authenticated driver’s matching profile is displayed. Pending, rejected or unverified drivers cannot go online. Going online requires a recent device location and backend confirmation. Ride acceptance, transitions, passenger chat, maps navigation, typed pickup PIN verification and completion confirmation retain their existing behavior. Approval and vehicle details remain read-only.

Native Robolectric fixture previews in `images/driver-overview.png`, `images/driver-fleet-dark.png`, `images/driver-account-light.png` and `images/driver-account-dark.png` show the actual composables. Tests cover identity isolation, fare calculation, approval restrictions, busy acceptance, PIN privacy, completion confirmation, the two navigation destinations and account setting callbacks.

Before release, test verified sign-in, location permission recovery, availability confirmation, acceptance races, wrong/right PIN, chat, maps and completion against staging on an emulator or Android device. Rendering tests do not validate real GPS, push delivery or Firebase sign-in. The local Firebase SDK configuration is ignored and is not committed.

Validation: all 89 Android unit/UI tests passed, release Kotlin compilation passed, and the debug APK built successfully. Real-device testing remains outstanding.
