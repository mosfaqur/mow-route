# MOW Route — New Zealand Red Cross · Meals on Wheels

An Android route and delivery companion for **New Zealand Red Cross – Meals on Wheels** volunteers. It scans the printed delivery sheet on the phone, reads it on the device, lets you check the result, plans the route, and records each delivery as you drive.

*Volunteer-built internal app for New Zealand Red Cross – Meals on Wheels runs.*

## Red Cross Branding

- **Launcher & Home header**: `#C8102E` crimson cross emblem on white (`ic_launcher_foreground`, `ic_red_cross`) paired with the `New Zealand Red Cross · Meals on Wheels` header badge on Home.
- **High-contrast Red & Slate theme**: Custom light and dark Material 3 colour palettes designed for daylight legibility and night driving, switchable between `Auto`, `Light`, and `Dark` in **Settings → Appearance**.
- **Reports & notifications**: Branded `NEW ZEALAND RED CROSS · MEALS ON WHEELS` crimson emblem header on exported A4 PDF reports, `New Zealand Red Cross – Meals on Wheels` header lines on copied/shared text and Gmail PDF drafts, and `Red Cross · MOW Route` on the ongoing delivery notification.

## What it does

1. **Scan**: scan 1 to 3 pages of the printed sheet with the ML Kit document scanner. Text is read on the phone. The scan images are deleted once they are read. (In debug builds, **Load test images (debug)** lives under **Settings → Debug tools**.)
2. **Review**: check the clients, stops, meals, labels and flags. Struck-through handwriting is shown and never stored unless you keep it. Totals are checked against the sheet's footer after every edit.
3. **Plan**: find a pin for each address (Google Places), then calculate a route (Google Routes) using side-by-side **Order** (`Optimised`, `My usual`, `Sheet order`, `Custom`) and **Ends** (`Depot`, `Last stop`, `Home`) dropdowns. Configure Depot and Home return addresses in **Settings → Depot and home address**, view the map full screen, and move pins by tap or drag.
4. **Deliver**: one stop at a time, with navigation, the address read aloud, a welfare line button, large meal badges, a persistent meal timer, a `1:30 PM` delivery cutoff warning banner with one-tap coordinator call, quick follow-up chips (`Not sighted`, `Client unwell`, `Hard to find`, `Meals short`) + stop note, and a sticky outcome bar (`Delivered`, `Left in cooler (not sighted)`, `No answer`, `Can't deliver`, `Skip`) locked while moving above 10 km/h. An ongoing notification shows the next stop. Supports red & slate light and dark high-contrast themes.
5. **Summary**: run and drop-off timing (hub pickup time, per-stop timestamps, gaps), follow-up / leftover meal alert card with quick dial (`Call Welfare`, `Coordinator`), colour-coded route map (`D`, `H`, numbered stops), copy/share text, one-tap Gmail PDF draft (`Email PDF` / `Email PDF to <name>`), and a single-page A4 PDF report named `<delivery-date>-<route-name>.pdf` (`#`, `Address`, widened 2-line-capable `Outcome` column showing full `"Left in cooler (not sighted)"` and follow-up notes, `Drop`, `From pickup`, `Since last`, `Meal out`, plus volunteer contact details).

## Snapshots

*All snapshots below use synthetic test data (`Testville`), stand-in contact details, and a synthetic map — no real client or volunteer information is included.*

<table>
  <tr>
    <td align="center"><strong>Home (Red Cross badge)</strong><br><img src="docs/snapshots/01-home.png" width="210" alt="Home screen with New Zealand Red Cross badge"/></td>
    <td align="center"><strong>Scan</strong><br><img src="docs/snapshots/02-scan.png" width="210" alt="Scan screen"/></td>
    <td align="center"><strong>Review</strong><br><img src="docs/snapshots/03-review.png" width="210" alt="Review screen"/></td>
    <td align="center"><strong>Plan route</strong><br><img src="docs/snapshots/04-plan.png" width="210" alt="Plan route screen"/></td>
  </tr>
  <tr>
    <td align="center"><strong>Deliver</strong><br><img src="docs/snapshots/05-delivery.png" width="210" alt="Delivery screen"/></td>
    <td align="center"><strong>Run summary</strong><br><img src="docs/snapshots/06-summary.png" width="210" alt="Run summary screen"/></td>
    <td align="center"><strong>Single-page PDF report (Red Cross header)</strong><br><img src="docs/snapshots/07-pdf-report.png" width="210" alt="Single-page A4 PDF report with Red Cross branding"/></td>
    <td align="center"><strong>Settings</strong><br><img src="docs/snapshots/08-settings.png" width="210" alt="Settings screen"/></td>
  </tr>
</table>

## Privacy

- The sheet contains clients' names, addresses and health information. **It stays on the phone.**
- Only address strings (and the coordinates that come back) go to Google, for the Places and Routes calls. The depot address and (when **Ends → Home** is used) the volunteer home address are sent the same way. Nothing else leaves the phone automatically; reports and PDFs only leave the phone when you explicitly choose **Copy**, **Share**, or **Email PDF**.
- No analytics, crash-reporting, or advertising SDKs.
- `android:allowBackup="false"`, and the data extraction rules exclude everything from cloud backup and device transfer.
- Sheets, open or finished, are **deleted 15 days** after they were last changed. Change this in Settings (1 to 365 days). You can also delete all stored sheets from Settings, or one sheet from its Summary.
- Release builds never log client data. Debug builds may, behind `BuildConfig.DEBUG`. The debug test-image button and the OCR dumps exist only in debug builds.

## Cost safety

- Google charges per request. Addresses are cached per address on the phone, so each address is searched once.
- One Routes call is made per "Calculate route".
- The app refuses more than **300 Google requests per day** on the phone by default (`DailyRequestBudget`, changed in Settings, 20 to 2000). That is a guard against a runaway loop, not a budget.
- Set a budget alert in the Google Cloud console. That is the real backstop.

## Setup

Requirements: JDK 21 (the system default JDK 25 is not used), and the Android SDK platform for compileSdk 37.2 (see `app/build.gradle.kts`).

```sh
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/path/to/android-sdk     # or set sdk.dir in local.properties
```

1. Create `secrets.properties` in the project root with your Maps key:
   ```
   MAPS_API_KEY=your-key-here
   ```
   This file is git-ignored. Never commit it or print the key. `local.defaults.properties` is a committed placeholder.
2. *(Optional)* Create `local-contacts.properties` (also git-ignored) if you want pre-filled coordinator defaults built into `BuildConfig` (`DEFAULT_RECIPIENT_NAME`, `DEFAULT_RECIPIENT_ROLE`, `DEFAULT_RECIPIENT_EMAIL`, `DEFAULT_COORDINATOR_NUMBER`). You can also enter or edit all volunteer, coordinator, depot, and home details directly in **Settings**.
3. In the Google Cloud console, enable **Maps SDK for Android**, **Places API (New)** and **Routes API**.
4. Restrict the key to **Android apps**: package `nz.volunteer.mowroute` (and `nz.volunteer.mowroute.debug` for debug builds), with the SHA-1 of each signing key. The debug SHA-1 is in `PROGRESS.md`.
5. Build and install the debug app:
   ```sh
   ./gradlew installDebug
   ```
6. Run the unit tests (the parser has 64 JVM tests, and the real-sheet tests skip when the git-ignored photo dumps are absent):
   ```sh
   ./gradlew test
   ```

## Release build

1. Create a keystore once, somewhere outside the repo. Keep the passwords safe; losing the key means you cannot update the app.
   ```sh
   keytool -genkeypair -v -keystore ~/keys/mow-route.jks -alias mow-route -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Create `keystore.properties` in the project root (git-ignored):
   ```
   storeFile=/home/you/keys/mow-route.jks
   storePassword=...
   keyAlias=mow-route
   keyPassword=...
   ```
3. Build:
   ```sh
   ./gradlew assembleRelease
   ```
   Without `keystore.properties` the APK is unsigned and cannot be installed.
4. Add the **release** SHA-1 to the Maps key restriction. Then set `ANDROID_CERT_SHA1` in the release build type of `app/build.gradle.kts` (it is empty until you do), so REST calls from the release build are accepted. Until then, Places and Routes calls from a release build will be refused:
   ```sh
   keytool -list -v -keystore ~/keys/mow-route.jks -alias mow-route
   ```

The release build is not minified yet. It is about 56 MB, mostly the ML Kit and Maps libraries. Enabling R8 needs keep rules for Ktor, Room and serialization, and it has not been tested.

## Known limits

- **OCR misreads happen.** Two were found in the sample sheet (WILLIEMS for WILLIAMS, and a lost quote in 'Deaf'). Review is where they are corrected.
- **Routes over 25 stops** are not split. The app falls back to a straight-line order, marked approximate.
- **Delivery needs GPS.** Outcome buttons stay locked until the phone has a fix and is under 10 km/h.
- **Welfare number** defaults to `0800720000` (from the project plan). Set it and the **Coordinator mobile** in Settings, and confirm them with your coordinator.
- **Delivery cutoff** defaults to `13:30` (1:30 PM), and **Meal warning** defaults to 60 minutes. Both can be adjusted in Settings; confirm food-safety and cutoff rules with your coordinator.
- **No cloud parser.** Parsing is entirely on the phone.

## Project layout

- `app/`: Android app (Compose, Material 3, Room, Ktor, maps-compose, ML Kit).
- `parser/`: pure Kotlin. OCR model, sheet parser, review edits, totals, route rules, delivery rules. JVM-tested.
- `docs/snapshots/`: sanitized sample app screenshots and rendered PDF report.
- `scripts/`: `smoke.sh` (install, launch, screenshot), `tap-desc.sh` (debug helper).
- `CHANGELOG.md`: release and UI/UX change history.
- `PROGRESS.md`: milestone log and phone-test results.
- `CLAUDE.md`: project conventions.
