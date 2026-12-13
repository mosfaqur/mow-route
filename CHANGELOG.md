# Changelog

All notable changes to **MOW Route** are documented in this file.

## [Unreleased] - 2026-12-13

### Added
- Appearance selector in Settings (`Auto`, `Light`, `Dark` segmented buttons via `ThemeMode` and `AppSettings.observeThemeMode`), switching `MOWRouteTheme` and system status/navigation bar contrast immediately.
- High-contrast red & slate light and dark Material 3 color theme (`MOWRouteTheme` and `MowTheme.colors`) with Red Cross emblem launcher icon (`ic_launcher_foreground` `#C8102E` on `#FFFFFF`), Home top-bar badge (`New Zealand Red Cross · Meals on Wheels`), notification branding, and Red Cross – Meals on Wheels PDF/text/email report headers.
- Consistent top bars with Back navigation and safe-area padding across Home, Scan, Review, Plan, Delivery, Summary, and Settings.
- Meal badges (`24 sp`) and `28 sp` stop addresses on Delivery, a configurable delivery cutoff warning (`13:30` / `1:30 PM` default), quick follow-up chips (`Not sighted`, `Client unwell`, `Hard to find`, `Meals short`) + stop note (`SheetDatabase` v6, `MIGRATION_5_6`), and a sticky outcome bar with `Delivered`, `Left in cooler (not sighted)`, `No answer`, `Can't deliver`, and `Skip`.
- Persistent per-run meal timer (`MealTimerStore`) shared by `DeliveryViewModel` and `DeliveryService`, recording drop-off timestamp (`HH:mm`) and `mealOutMinutes` per stop (`SheetDatabase` v4, `MIGRATION_3_4`), displayed in `SummaryScreen` and `RunSummaryText` export (including `Max meal out` and late warning highlights).
- Hub pickup timestamp (`RunEntity.pickedUpAt`, `SheetDatabase` v5, `MIGRATION_4_5`), per-stop elapsed/gap timing (`fromPickupMinutes`, `sincePreviousMinutes`), embedded `RunMap`, `Share text`, and single-page A4 `RunReportPdf` shared via read-only `FileProvider` (`file_paths.xml`).
- Volunteer contact settings (`volunteerName`, `volunteerEmail`, `volunteerPhone` in `AppSettings` and `SettingsScreen`) included in exported PDF and text run reports.
- Volunteer home return address (`DepotStore.loadHome` / `saveHome`) configured alongside depot address in Settings, with `EndOption.RETURN_HOME` (`Home` option under route `Ends` on Plan), `H` map marker on Plan/Summary/`RunReportPdf`, automatic address/Summary reload on resume, and a compact Plan screen focused on map, options, and stops.
- One-tap Gmail email draft on Summary (`Email PDF` / `Email PDF to <name>`, with configurable recipient name, title, and email in Settings and optional defaults injected via git-ignored `local-contacts.properties`) attaching the single-page A4 PDF report via `FileProvider` with `RunReportEmail` subject, summary body, and follow-up list.
- Coordinator mobile setting and follow-up/leftover-meal alert card on Summary with quick dial for Welfare and Coordinator.
- Default data retention shortened from 30 days to 15 days (`AppSettings.DEFAULT_RETENTION_DAYS`), and `.gitignore` updated to exclude `*.docx` and `local-contacts.properties`.
- Sanitized sample snapshots (`docs/snapshots/`) and updated GitHub documentation in `README.md`.
- Meal editing in Review (`SheetEdits.setMeals`), full-screen client editor, and 1-tap `Mark checked` for OCR-unsure fields.
- Numbered map markers (`D`, `1`, `2`…) and a full-screen map stop-selector for tap-to-place pin repositioning on the Plan screen.
- Per-sheet delete action and colored status pills (`To review`, `Ready to plan`, `Finished`) on Home, plus `SnackbarHost` feedback on Summary and Settings and an unsaved-changes Back prompt in Settings.
- Bundled vector icons for navigation, speech, welfare call, meal timer, pin search, settings, add, delete, and stop reordering.
- Accessibility semantics (`heading`, `stateDescription`, merged card rows, and `48 dp` toggleable flag rows).

### Changed
- Unified the `Order` and `Ends` selectors on Plan route (`OptionsCard` / `OptionDropdown`) into matching side-by-side dropdown controls with vector chevrons and highlighted active options.
- Moved the debug-only `Load test images (debug)` action out of Home and Scan into Settings (`Debug tools` section, `BuildConfig.DEBUG` only) with unsaved-changes confirmation when navigating away.
- Consolidated Review completion into a single sticky `Finish & plan route` action.
- Replaced wide `Up`/`Down` text buttons on Plan stop rows with compact `48 dp` icon buttons, and prioritized `Calculate route` vs. `Start delivery` based on route readiness.
- Updated `PlanMap` camera framing to fit all pins using `LatLngBounds` and immediately preview `Sheet order` / `My usual` selections in the stop list.

### Fixed
- Widened the PDF `Outcome` column in `RunReportPdf` (reclaiming spare address/timing margin), added 2-line outcome wrapping when page height allows, printed full `Left in cooler (not sighted)` labels, and deduplicated redundant `Not sighted` tags.
- Fixed `"Find pins"` disappearing on the Plan screen when the depot was already cached while stops still needed pins.
- Fixed meal timer unexpectedly resetting after recording each stop.
- Fixed orphaned PDF reports outliving retention/delete by centralizing report cleanup in `SheetRepository` (`discard`, `purgeRunsBefore`, `deleteAllRuns`), and named exported PDFs `<delivery-date>-<route-name>.pdf` inside per-run report directories.
- Fixed PDF `Meal out` column truncation and unguarded header text, empty-map 4-second `captureMap` delay (added `makingPdf` busy state), and unnumbered initial `RunMap` markers.
- Replaced deprecated `Locale` constructor, deprecated `maps-compose` marker/drag APIs, and deprecated 2-arg `CancellableContinuation.resume`.

## [1.0.0] - 2026-12-12

### Added
- Initial release (`M1`–`M7`): on-device ML Kit document scan & OCR, pure-Kotlin sheet parser (`:parser`), Review screen with Room persistence, Google Places/Routes planning & map, foreground-service Delivery mode with 10 km/h GPS speed lock, Summary export, Settings, retention purge, and daily Google request cap.
