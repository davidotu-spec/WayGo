# Unified passenger Account

Passenger navigation now has two destinations: Ride and Account. Account brings trip history and account settings together, replacing the duplicate Activity/Account routes. The header has one section-switch action; sign-out lives in Account.

The new interface includes a compact profile card, completed-trip/recorded-fare summaries, trip details and filters, saved places, sign-in/password options, help, and appearance settings. Colors follow the app's light/dark theme. Profile edits wait for the owner's Firestore write to be confirmed before updating the local profile. Saved places are kept on the device and use selected known coordinates.

Account history comes from the authenticated passenger's server records. It excludes other passengers, active requests, local demo history and driver activity; historical PINs are not displayed. Loading and failed requests show distinct states rather than false zero totals.

Removed from this area: demo promotional inbox messages, placeholder wallet/card-linking features, repeated portal/mode cards, emoji/photo customization, simulated preferences, and the alternate local/cloud history screens. Driver Fleet remains accessible through the existing section sheet. Email identity changes and driver approval are not editable profile fields.

Native Robolectric fixtures render `images/passenger-account-light.png` and `images/passenger-account-dark.png`; these are UI previews, not evidence of a real device session. Device QA should cover sign-in, profile persistence/reload, owned trip details, saved destinations, theme changes and confirmed sign-out.

Validation: 88 Android unit/UI tests passed, release Kotlin compilation passed, and the staging debug APK built successfully. Real-device testing remains outstanding.
