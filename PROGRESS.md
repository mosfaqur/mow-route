# MOW Route – progress

## Status
- **Milestone 1 (Skeleton): DONE** (approved).
- **Milestone 2 (Scan + OCR dump): BUILT, INSTALLED, TESTED ON PHONE.** Gallery-import path not verified.
- **Milestone 3 (Parser): BUILT, TESTED – approved to proceed.**
- **Milestone 4 (Review + Room): BUILT, TESTED ON PHONE – approved to proceed.**
- **Milestone 5 (Geocode, route, map): BUILT, PARTLY TESTED ON PHONE – approved to proceed.**
- **Milestone 6 (Delivery mode): BUILT, PARTLY TESTED ON PHONE – approved to proceed.**
- **Milestone 7 (Hardening, README, release): BUILT, release APK builds UNSIGNED – waiting for your OK and a keystore.**

## Done
- `.gitignore` created (secrets, local.properties, keystores, samples/, screenshots/, *.jpeg/*.jpg, real parser fixtures, build output).
- `git init` (local only at the time, no commits yet). Later pushed to the private GitHub repo `mosfaqur/mow-route`.
- `samples/page66.jpg` and `samples/page67.jpg` copied from the root photos (originals left in place, git-ignored).
- `CLAUDE.md` and `PROGRESS.md` written.

## Prerequisite check (2026-12-12)
- JDK: 21 and 25 installed; default is 25. Plan: Gradle on JDK 21.
- adb: present. Device `f74439fa` (RMX3363) authorised, Android 13 / SDK 33. Google Play services and Google Maps installed.
- Android SDK at `/usr/lib/android-sdk` (Debian package): platform android-34 and build-tools 34.0.0 only. No sdkmanager/cmdline-tools. `ANDROID_HOME` unset. No `local.properties`.
- No `gradlew` yet (no Gradle on PATH).
- Network reachable: dl.google.com, services.gradle.org, maven.google.com.
- `secrets.properties` present with one `MAPS_API_KEY=` line (not opened).

## Run report PDF & Summary polish (2026-12-13)
- **Pickup timing & Summary map (`8f6ccae`, `c56b7ee`)**: added `RunEntity.pickedUpAt` (`SheetDatabase` v5, `MIGRATION_4_5`), per-stop pickup/gap timing in Summary and `RunSummaryText`, embedded `RunMap`, text `Share`, and `RunReportPdf` shared via `FileProvider` (`file_paths.xml`).
- **Fixes & hardening**: centralized PDF report & meal timer cleanup inside `SheetRepository` (`discard`, `purgeRunsBefore`, `deleteAllRuns`) and named exported PDFs `<delivery-date>-<route-name>.pdf` inside `files/reports/<runId>/` (tested in `DeliveryRulesTest`) so exported PDFs have clear share names and cannot outlive retention or deletion; rearranged `RunReportPdf` into a compact single-page A4 layout (2-column Summary/Timing + Route map above dynamic-height Stops table); added Volunteer name, contact email, and contact number to `AppSettings` / `SettingsScreen` and included them in `RunReportPdf` and `RunSummaryText`; guarded `captureMap` when `mapStops` is empty with a `makingPdf` busy state; initialized `MapsInitializer` in `RunMap` for immediate numbered markers; compacted the Summary bottom bar to 2 rows; deduplicated `DeliveryRules.mealOutMinutes` and `outcomeColor` and added unit tests in `DeliveryRulesTest`.
- **Volunteer home return address & cleaner Plan**: added `EndOption.RETURN_HOME` in `RoutePlan`, `loadHome`/`saveHome` in `DepotStore`, `Depot address` and `Home address` under `Depot and home address` in `SettingsScreen`, compact `Ends` chips (`Depot`, `Last stop`, `Home`) + `H` marker on `PlanScreen` (moving address editing to Settings with a prompt + `Settings` button when missing or not found, reloading on resume), `H` marker in `SummaryScreen`/`RunReportPdf`, and lifecycle-resume refresh in `SummaryScreen`.
- **One-tap Gmail report draft**: added configurable coordinator recipient settings (`AppSettings`/`SettingsScreen` with optional local defaults loaded via git-ignored `local-contacts.properties`), `RunReportEmail` formatting in `DeliveryRules`, `<queries>` for `com.google.android.gm`, and a primary `Email PDF` action on `SummaryScreen` that attaches the generated PDF and opens Gmail compose in one tap (with generic chooser fallback).
- **Red Cross branding & repo hygiene**: kept `OrderMode.OPTIMISED` default; added configurable `13:30` (1:30 PM) delivery cutoff warning and `Coordinator mobile` quick-dial setting; added `Left in cooler (not sighted)` outcome plus follow-up chips/notes (`SheetDatabase` v6 `MIGRATION_5_6`) surfaced in Summary, `RunReportPdf`, `RunSummaryText`, and `RunReportEmail`; shortened default sheet retention to 15 days; branded the launcher icon (`#C8102E` cross on white), Home badge, notification, Settings About, PDF header, and email/text reports with New Zealand Red Cross – Meals on Wheels branding alongside the high-contrast red & slate palette; and added `*.docx` + `local-contacts.properties` to `.gitignore` so personal emails and driver instructions stay out of GitHub.
- **Settings debug tools & live device audit**: moved `Load test images (debug)` from Home (`Screens.kt`) and Scan (`ScanScreen.kt`) into `SettingsScreen` (`Debug tools`, `BuildConfig.DEBUG` only, wired in `AppNav.kt`), walked through all screens live on `RMX3363`, cleaned up Plan route's `OptionsCard` so `Order` and `Ends` sit side-by-side as matching `OptionDropdown` buttons, widened `RunReportPdf`'s `Outcome` column (`outcomeWidth` 74 → 152 pt) with 2-line wrap support and deduplicated `Not sighted` notes, and added an **Appearance** (`Auto` / `Light` / `Dark`) segmented switcher in Settings (`AppSettings.observeThemeMode`, `ThemeMode`, `MainActivity`, `Theme.kt`) installed to Pixel 8 Pro (User 0).
- **Checks**: 64 parser tests pass (`0` failed, `0` skipped); `assembleDebug` and `assembleRelease` pass.

## Drop-off meal-out tracking in Summary (2026-12-13)
- **Room DB v4 (`MIGRATION_3_4`)**: added nullable `mealOutMinutes` column to `deliveries` (`DeliveryEntity`), keeping all existing runs and deliveries intact.
- **Per-drop-off capture**: extracted `MealTimerStore` so both `DeliveryViewModel` and `DeliveryService` (notification `Delivered` action) keep the meal timer running from pickup and record `DeliveryRules.mealOutMinutes(startedAt, now)` at each stop outcome.
- **Summary & export**: `SummaryScreen` and `RunSummaryText.build` now show each stop's drop-off time (`HH:mm`), meal-out duration (`meal out X min`, highlighted if over `mealWarningMinutes`), and `Max meal out` in the header and copied text.
- **Checks**: 60 parser tests pass (`0` failed, `0` skipped); `installDebug` and `assembleRelease` pass; DB v3→v4 migration and Summary screen verified on `RMX3363` with no crashes in `logcat`.

## UI/UX improvement pass (2026-12-13)
- **Theme & system bars**: replaced baseline M3 purple with a high-contrast teal/slate light & dark palette (`Theme.kt`, `MowTheme.colors`) matching the launcher icon, and enabled edge-to-edge display (`MainActivity`).
- **Delivery screen**: added `24 sp` meal badges per client, bumped addresses to `28 sp`, replaced empty clickable chips with color-coded warning/label badges, moved `Navigate` / `Speak` / `Welfare` into a compact action row, moved `Delivered` / `No answer` / `Can't deliver` / `Skip` into a sticky bottom bar, and added a top bar with Back, progress count, `Undo`, `Finish`, GPS status pill, and a persistent per-run meal timer (`SharedPreferences`, no longer reset on stop record).
- **Plan screen**: fixed `"Find pins"` visibility so it appears whenever any stop or depot lacks a cached pin; added a top bar (`Save usual`), `LatLngBounds` camera framing, numbered map markers (`D`, `1`, `2`…), full-screen tap-to-place pin selector, immediate `Order` mode preview, clear `Calculate route` / `Start delivery` hierarchy, and `48 dp` up/down icon buttons.
- **Review screen**: added a top bar (`+` Add client, `Discard`), sticky `"Finish & plan route"` bottom bar (replacing duplicate bottom buttons), 1-tap `"Mark checked"` on OCR-unsure cards, and a full-screen client editor with **Meals** editing (`SheetEdits.setMeals` + unit test) and `48 dp` toggleable flag rows.
- **Home, Scan, Summary, Settings**: added consistent top bars (`Settings` gear and per-sheet delete on Home; delete and `SnackbarHost` copy feedback on Summary; inline range hints, sticky `"Save settings"` bar, and unsaved-changes Back prompt on Settings; scan tips on Scan) plus heading/state TalkBack semantics.
- **Checks**: 59 parser tests pass (`0` failed, `0` skipped); `installDebug` and `assembleRelease` (unsigned, `lintVitalRelease`) pass with zero warnings; light and dark modes verified on `RMX3363` with no crashes in `logcat`.

## Plan fixes
- Depot: the stored address was garbled by an earlier test entry. It has been cleared, so the Plan and Settings fields are empty. Enter the real depot address in Settings or on the Plan screen. No address was guessed.
- Order and Route-ends chips now wrap onto a second line (FlowRow). All four order options, including Custom, are visible on a phone.
- Checked on the phone: Settings saved the cleared depot; Plan shows "Enter the depot address."; all four order options are visible. Not checked: a route calculation with the new depot.

## Navigation fix after review
- Cause: "Finish review" set the sheet to DONE, the same status as a finished delivery. Home sent DONE sheets to Summary, which had no link to Plan or Delivery, so the route and navigation were unreachable.
- Fix: a new REVIEWED status means review is finished and the sheet is ready to plan and deliver. Finish review opens the Plan screen. Home labels it "Ready to plan and deliver" and opens Plan. DONE now only means delivery is finished. Summary gets "Plan route" and "Start delivery" buttons, so sheets finished under the old behaviour can still be reached.
- Checked on the phone: Load test images, Review, Finish review lands on Plan; Home shows "Ready to plan and deliver" and tapping it opens Plan. Not checked on the phone: Summary's new buttons, and the full path Plan to Start delivery to Finish run.
- Debug data note: runs 5 and 6 on the test phone were marked DONE by the old Finish review (no deliveries). They reach Summary, and from there Plan route works.

## UX round after milestone 7
- Cause of "last scan gone": Home only offered the newest open sheet. After "Finish review" or delivery a sheet disappeared with no way back, and older open sheets were unreachable (and never purged). Home now lists every stored sheet (open and finished) with stop count, sheet date and scan time. Open ones go to Review; finished ones go to the Summary.
- Settings is real now: depot address, welfare number, meal warning (15 to 240 min), keep-sheets days (1 to 365), daily Google request cap (20 to 2000), delete all stored sheets, version and privacy note. Delivery and the request budget read these values.
- Retention applies to unfinished sheets too (they were never purged before).
- Summary has "Delete this sheet" (with confirmation).
- Review: totals collapse to one line when they match ("Details" opens them); mismatches open automatically.
- Checks: 58 parser tests pass; release build succeeds (unsigned). On the phone: Home list shows persisted sheets, Settings renders, the review opens from the list and the totals card is collapsed. Not exercised on the phone: meal-warning validation (typing in the field was not completed), Save, delete-all and delete-sheet.
- Found, not fixed: the saved depot address is garbled (from an earlier test entry). Fix it in Settings > Depot address. Review keeps "Plan route" and "Finish review" at the bottom of a long list; a sticky bottom bar would be better. Screens rely on the system Back gesture; there is no top bar with a Back button.

## Milestone 7 – what's in place
- Privacy audit: every log call checked. Client data is logged only behind `BuildConfig.DEBUG`, or never. Debug-only screens and OCR dumps are guarded. Merged release manifest: `allowBackup="false"`, data extraction rules exclude everything from cloud backup and device transfer, no analytics, crash or ad SDKs, and the Maps key appears only as the SDK meta-data entry.
- Retention: finished runs are deleted 30 days after they were finished (`HomeViewModel.RETENTION_DAYS`). Discard and purge now delete deliveries, stops and the run explicitly, not via foreign-key cascade (`SheetDao.deleteRunCompletely`).
- Cost safety: `DailyRequestBudget` allows 300 Google requests per day on the phone. Retries count. Over the cap, the app shows a message. The Cloud console budget alert is still the real backstop, and it is not set from this repo.
- Release signing: `keystore.properties` (git-ignored) enables signing. Without it, `assembleRelease` produces an unsigned APK, which cannot be installed. No keystore was created.
- Version bumped to 1.0.0 (versionCode 1). `ANDROID_CERT_SHA1` for release is still empty.
- README.md: setup, privacy, cost safety, release steps, known limits.
- Checks: 58 parser tests pass. `assembleRelease` succeeds (unsigned). Debug install launches on the phone with no crash, and the purge runs on Home at start.
- Not done: a TalkBack pass on device. The phone's accessibility was not exercised. Error states beyond the Maps messages were not reviewed.

## Milestone 6 – what's in place
- Delivery screen (`ui/delivery`): one current stop (next in plan order) with its clients, flags, labels and instructions; Navigate (Google Maps navigation, browser fallback); Read address (text to speech, en-NZ, unit form spoken as "unit 2, 192"); Welfare line (opens the dialler, does not dial); meal timer with a warning after 60 minutes; Delivered / No answer / Could not deliver / Skip; Undo last outcome; Finish run (asks first if stops are left); keeps the screen on.
- Speed lock: outcome buttons are disabled unless GPS has a fix and speed is at or below 10 km/h. The same check runs for the notification's "Delivered" action, so it cannot bypass the lock.
- Foreground service (`delivery/DeliveryService`, type location): GPS for speed, and a private notification ("Next: …", Delivered and Stop actions). The lock-screen version is generic ("Delivery in progress"); no client names are shown.
- Outcomes are saved per stop in `deliveries` (DB version 3, `MIGRATION_2_3`), so a run survives a restart. Undo clears the most recent outcome.
- Summary screen (`ui/summary`): tally, every stop with its client IDs and outcome, Copy summary (clipboard), Back to home. Finishing the run marks it DONE and removes Resume from Home.
- Pure logic in the parser module (tested): speed lock threshold, next pending stop, meal timer, speakable unit address, tally, summary text. 58 parser tests pass.
- Permissions added: fine and coarse location, post notifications, foreground service, foreground service location.

### Phone checks (2026-12-12, debug build)
- Migration 2 to 3 opened the existing database without errors.
- Delivery started: GPS banner shown, outcome buttons correctly disabled while there is no fix. The service ran, and the notification showed "Next: unit 2, 192 New Windsor Road, New Windsor" with a Delivered action.
- Finish run with 11 stops left showed the confirmation. The summary listed every stop as To do. After finishing, the service stopped and Resume was removed from Home.
- Not verified on the phone: recording an outcome (needs a GPS fix under 10 km/h, which this desk does not give), the Delivered action from the notification, Navigate, Read address, Welfare line, the meal timer, and Undo. They are implemented, but not exercised.

### Decisions to confirm
- The welfare number `0800720000` is the one in the project plan. Confirm it with the coordinator before relying on it.
- The 60-minute meal warning is my assumption. Confirm the food-safety limit.
- Without a GPS fix, the outcome buttons stay locked. This is deliberately strict; indoors, the driver must wait for a fix.
- Location is required to start a delivery (it is needed for the speed lock).

## Milestone 5 – what's in place
- Pins: Places API (New) text search, one call per address, at most 4 at once, results cached per address (`locations` table, DB version 2 with `MIGRATION_1_2`). Biased to Auckland. A result is OK only if it is inside Auckland and its text contains the house number and the street name; otherwise CHECK ("Check on map") or NOT_FOUND.
- Routes: one `computeRoutes` call per "Calculate route". Modes: Optimised (Google reorders), My usual (ranks saved from "Save this order as my usual"), Sheet order, Custom (Up/Down buttons, then calculate). Ends: back to depot, or at last stop (return leg dropped from the total).
- Fallback: if the call fails, or there are more than 25 stops, a straight-line order is used and labelled approximate, with no route line.
- Retries: at most 2, with backoff, only for 429 and 5xx. Errors show Google's status word only (never the key, addresses or response body).
- Requests send the package name and the debug certificate SHA-1 (`X-Android-Package`, `X-Android-Cert`). The release SHA-1 is still empty (`ANDROID_CERT_SHA1` in release); release calls may be rejected by an Android-restricted key until M7.
- Map: maps-compose with numbered pins (blue OK, orange CHECK, violet manual), a depot pin, and the route line. A drag that ends on a pin is saved as a manual pin, and the route is marked stale.
- Depot: stored only on the phone (SharedPreferences). Its pin is cached under `depot:<text>`.
- Parser module (pure Kotlin, tested): `Geo` (Auckland bounds, distance), `Polyline` (encode/decode, checked against Google's published example), `GeocodeRules`, `RouteOrdering` (nearest neighbour + 2-opt), `RouteTotals`, and the `RunPlan` model. 51 parser tests pass.
- Plan is saved with the run (`planJson`), so it survives a restart.

### Phone checks (2026-12-12, debug build)
- Places: the depot ("Auckland Town Hall" as a stand-in; the user's real depot is not used in tests) and 11 stops were located, all OK. Google accepted the key with the debug headers.
- Routes: Optimised, back to depot: 34.6 km, about 52 min. At last stop: 20.9 km, about 34 min. The route line is drawn on the map.
- Found and fixed: marker drag-end fired on creation, so every pin was saved as a manual pin. Now only a real drag counts.
- Not verified on the phone: dragging a pin (the gesture panned the map instead), "Save as my usual", Up/Down reordering, and the straight-line fallback. These are implemented, but not exercised.
- Debug helper: the depot field was typed twice in one test, which garbled its text. That was test input, not an app bug.

### Limits to know about
- More than 25 stops in one route is not split: the app falls back to the approximate order.
- A stop with no readable address cannot be planned until it is fixed in Review.
- The depot must be found before a route can be calculated.
- Cost: each address is searched once (cached), plus one Routes call per calculation. Check Cloud billing before the sheet volume grows.

## Milestone 4 – what's in place
- Room 2.8.5 with KSP (`sheets.db`, app-private, excluded from backup). `RunEntity` (one row per scanned sheet, status OPEN or DONE, header and footer JSON) and `StopEntity` (one row per stop, JSON with its clients). Each save replaces a run's stops in one transaction.
- Deviation from the spec: there is no separate Client or Meal table. Clients are stored inside their stop's JSON. Nothing queries clients by field yet, so this is simpler. Revisit in M5 if we need per-client lookups or ClientMemory.
- Edits are pure functions in the parser module (`SheetEdits`), tested on the JVM: rename, address (moves the client to the matching stop, or starts a new one), instructions, labels, flags, mark OCR-unsure fields checked, keep or dismiss struck-through text, delete, split into own stop, move to another stop, merge stops, add a client the scan missed. A refused edit throws with a message the user can read, and nothing changes.
- Totals are recomputed after every edit (`SheetTotals.reconcile`, shared with the parser).
- Review screen: header (route, kitchen, date, pages), warnings, totals card, stop cards with clients, flags as chips, meals and labels (read only), struck-through handwriting with Keep and Dismiss, "Check (OCR unsure)" markers, Edit dialog, Merge, Add client, Finish review, Discard run (confirm).
- Not in M4: editing meals (totals show the gap until they are added in the app), and the pending "keep this OCR misread" flow beyond the Edit dialog.
- Home shows "Resume sheet review" for the newest OPEN run, so a review survives a force-stop.
- Tests: `./gradlew test` passes. Parser 39 (`SheetEditsTest` 14 new). The app has no unit tests yet; Room and the screen were checked on the phone.
- Phone check (debug build): test images → run 1 saved, totals match, Review shows 13 clients in 11 stops. Edit with an invalid name is refused inside the dialog. "Keep" on 9309's struck-through "pact" survives a force-stop. "Finish review" removes Resume from Home. No crashes in logcat. Screenshots: `screenshots/m4-review-top.png`, `m4-edit-dialog.png`, `m4-edit-rejected.png`, `m4-home-after-finish.png`.
- Debug helper `scripts/tap-desc.sh "<text or content description>"` taps an element on screen (uses adb uiautomator). Debug use only.
- Open runs from earlier test-image loads stay in the database. Only the newest OPEN run is offered for resume. Old ones are not deleted automatically (M7 retention).

## Milestone 3 – what's in place
- `:parser` package `nz.volunteer.mowroute.parser.sheet`: `Model.kt` (data model), `TextRules.kt` (meal codes, labels, names, addresses, instruction flags and date ranges), `PageReader.kt` (column detection from header x-positions, whole-line row assignment, footer totals), `RowBuilder.kt` (per-word handwriting scoring), `OnDeviceSheetParser.kt` (page order and dedupe, stops, reconciliation).
- Real sheet (pages 66 and 67, from the phone's OCR): 13 clients, 11 stops (8666+8667, 8150+8151), totals match for MN 13, DS 13, STD 6, SM 7, SDS 12, SD 1, FMN/FDS/FSD 0, Clients 13. FSM is NOT_READ because OCR did not read its number.
- Handwriting rejected (kept out of accepted fields, listed in `suspectedHandwriting`): `pact`, `dwehstu`, `route`, `y`, stray `)`.
- Known OCR misreads, documented in tests and kept for milestone 4 review: "WILLIEMS" for WILLIAMS (4514), and the closing quote in `'Deaf,` (4514 instructions).
- Tests (`./gradlew :parser:test`): 25 pass. `OcrJsonTest` 5, `RealSheetGroundTruthTest` 7, `SheetParserEdgeCasesTest` 13. The real-sheet tests skip when the git-ignored dumps are missing.
- Synthetic fixture `parser/src/test/resources/synthetic/ocr-synthetic-page.json` regenerated: one box per word, 3 clients, 2 stops, pen-mark junk.
- Edge cases covered: missing space and 0/O in meal codes, junk in Name and Instructions, address unit and wrap, Mc/Mt fixes, reverse page order, duplicate page, missing page, New Year address-change range.
- Phone check (debug "Load test images"): `OCR finished: pages=2 lines=136 ... Parsed 13 clients in 11 stops; totals match.` Logcat shows no crashes. Screenshots: `screenshots/m3-home.png`, `screenshots/m3-ocr-result.png`.
- Scan result summary now shows the parse counts (names and addresses are not logged).

## Milestone 2 – what's in place
- ML Kit document scanner 16.0.0 (`GmsDocumentScanning`, page limit 5, gallery import on, JPEG, full mode). Launched from Scan screen via `getStartScanIntent` and `StartIntentSenderForResult`.
- ML Kit Text Recognition 16.0.1, Latin default options. `app/.../ocr/OcrRunner.kt` maps ML Kit results to `:parser` data classes (blocks, lines, elements, boxes, confidence). ML Kit exposes confidence on lines and elements, so the dump keeps it.
- `:parser` OCR model + JSON codec: `parser/.../ocr/OcrModel.kt`, `OcrJson.kt` (schemaVersion 1).
- Scanned images are deleted after OCR succeeds; kept if OCR fails.
- Debug-only: "Load test images (debug)" on Home and Scan; per-image dumps `files/ocr-dumps/test-<name>.json` in app-private storage. Scanner dumps `scan-<ms>.json`. Release builds write no dumps and show no debug buttons (release compile checked with `assembleRelease`).
- Real fixtures pulled to `parser/src/test/resources/real/page66.json` (60 lines) and `page67.json` (76 lines). Git-ignored. Pulled with `adb exec-out run-as nz.volunteer.mowroute.debug cat files/ocr-dumps/<name>.json > ...` because app-private files cannot be `adb pull`ed.
- Synthetic fixture (committed, fake data): `parser/src/test/resources/synthetic/ocr-synthetic-page.json`.
- Tests: `./gradlew :parser:test` → 5 tests, 0 failures, including the real-fixture decode (runs only when `real/` has files).

### Device test results (Realme RMX3363)
- Test images via adb push to `/sdcard/Android/data/nz.volunteer.mowroute.debug/files/samples/` → OCR ran, dumps written, Scan result screen shows counts (60 + 76 = 136 lines). Screenshots: `screenshots/m2-home-debug.png`, `m2-scan-screen.png`, `m2-test-images-result.png`.
- Scanner opens on Start scanning, detects page edges, shows the gallery icon and "MOW Route will have access only to the images you scan". Screenshot not kept (live camera view).
- **Not verified:** a complete physical scan result and the gallery-import path. An accidental camera capture at 22:36 produced one scan (75 lines, the image was deleted after OCR), and its dump was removed.

### Gotchas found on the phone
- A folder created by `adb shell mkdir` (as the spec suggests) is owned by `shell` and the app could not list it. The app now calls `mkdirs()` itself before reading. If the folder already exists from adb, run `adb shell rm -r` on it, open the debug button once, then push the files.
- `content call ... scan_volume` returned success. Whether the scanner's picker then shows the images was not verified.

## Milestone 1 – what's in place
- Gradle wrapper 9.9.4 (`./gradlew`). Run with `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ANDROID_HOME=/root/android-sdk`.
- Versions (`gradle/libs.versions.toml`): AGP 9.5.3 (Kotlin built in), Kotlin 2.5.0 (Compose compiler plugin), compileSdk/targetSdk 37.2/37, minSdk 26, Compose BOM 2026.12.00, activity-compose 1.13.0, lifecycle 2.11.1, navigation-compose 2.10.2, core-ktx 1.19.1, Secrets plugin 2.0.1, JUnit 4.13.2.
- Modules: `:app` (Compose, Material 3, Navigation, placeholder screens Home/Scan/Review/Plan/Delivery/Summary/Settings) and `:parser` (pure Kotlin, empty for now).
- Maps key: Secrets plugin injects it into the manifest `com.google.android.geo.API_KEY` and into BuildConfig. Verified the merged manifest does not contain the placeholder. The value was not printed.
- `allowBackup=false`, `dataExtractionRules` excludes everything.
- `scripts/smoke.sh` installs, launches and saves `screenshots/smoke-home.png`. Last run: no AndroidRuntime errors.
- Screenshots: `screenshots/m1-home.png`, `m1-scan-placeholder.png` (not reviewed), `m1-settings-placeholder.png`, `smoke-home.png`.
- Tests: `./gradlew test` passes, but there are no tests yet. Parser tests start in milestone 3.
- Git: `git init` done; nothing committed yet.

### Identifiers for the Maps key restriction
- applicationId (release): `nz.volunteer.mowroute`
- applicationId (debug): `nz.volunteer.mowroute.debug`
- Debug SHA-1: `36:97:46:A0:00:2A:4C:07:5B:89:DD:71:E6:DC:00:09:7E:21:C5:A1`
- Add the release SHA-1 before milestone 7.

### Open items
- Milestone 1 does not include the Maps SDK, Places, Routes or ML Kit. Those arrive in milestones 2 and 5.
- A Maps key restriction for the Android apps still needs to be added in the Cloud console (you do this).
- Launch log shows "MainActivity created" twice, about 120 ms apart, in one process. Not investigated yet.

## Toolchain installed (2026-12-12)
- Android cmdline-tools (latest): `~/android-sdk` (`sdk.dir` in git-ignored `local.properties`).
- Installed: platform-tools 37.0.3, `platforms;android-37.2` (latest stable; betas excluded), `build-tools;37.0.0`. Licences accepted.
- Gradle 9.9.4 (checksum verified): `~/gradle-dist/gradle-9.9.4/bin/gradle`. Not on PATH.
- Using `/usr/lib/jvm/java-21-openjdk-amd64` for Gradle.

## Next
Your OK on milestone 7. Then: create the release keystore (outside the repo), add `keystore.properties`, set the release SHA-1 in the Maps key restriction and `ANDROID_CERT_SHA1`, and decide on the optional cloud parser (not built without your OK).
