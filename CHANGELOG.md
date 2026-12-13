# Changelog

All notable changes to **MOW Route** are documented in this file.

## [Unreleased] - 2026-12-13

### Added
- High-contrast light and dark Material 3 color theme (`MOWRouteTheme` and `MowTheme.colors`) matching the `#1F6F5C` launcher palette, with edge-to-edge system bar handling.
- Consistent top bars with Back navigation and safe-area padding across Home, Scan, Review, Plan, Delivery, Summary, and Settings.
- Meal badges (`24 sp`) and `28 sp` stop addresses on the Delivery screen, plus a sticky outcome bar (`Delivered`, `No answer`, `Can't deliver`, `Skip`) so stops can be recorded without scrolling.
- Persistent per-run meal timer (`MealTimerStore`) shared by `DeliveryViewModel` and `DeliveryService`, recording drop-off timestamp (`HH:mm`) and `mealOutMinutes` per stop (`SheetDatabase` v4, `MIGRATION_3_4`), displayed in `SummaryScreen` and `RunSummaryText` export (including `Max meal out` and late warning highlights).
- Hub pickup timestamp (`RunEntity.pickedUpAt`, `SheetDatabase` v5, `MIGRATION_4_5`), per-stop elapsed/gap timing (`fromPickupMinutes`, `sincePreviousMinutes`), embedded `RunMap`, `Share text`, and single-page A4 `RunReportPdf` shared via read-only `FileProvider` (`file_paths.xml`).
- Volunteer contact settings (`volunteerName`, `volunteerEmail`, `volunteerPhone` in `AppSettings` and `SettingsScreen`) included in exported PDF and text run reports.
- Sanitized sample snapshots (`docs/snapshots/`) and updated GitHub documentation in `README.md`.
- Meal editing in Review (`SheetEdits.setMeals`), full-screen client editor, and 1-tap `Mark checked` for OCR-unsure fields.
- Numbered map markers (`D`, `1`, `2`…) and a full-screen map stop-selector for tap-to-place pin repositioning on the Plan screen.
- Per-sheet delete action and colored status pills (`To review`, `Ready to plan`, `Finished`) on Home, plus `SnackbarHost` feedback on Summary and Settings and an unsaved-changes Back prompt in Settings.
- Bundled vector icons for navigation, speech, welfare call, meal timer, pin search, settings, add, delete, and stop reordering.
- Accessibility semantics (`heading`, `stateDescription`, merged card rows, and `48 dp` toggleable flag rows).

### Changed
- Consolidated Review completion into a single sticky `Finish & plan route` action.
- Replaced wide `Up`/`Down` text buttons on Plan stop rows with compact `48 dp` icon buttons, and prioritized `Calculate route` vs. `Start delivery` based on route readiness.
- Updated `PlanMap` camera framing to fit all pins using `LatLngBounds` and immediately preview `Sheet order` / `My usual` selections in the stop list.

### Fixed
- Fixed `"Find pins"` disappearing on the Plan screen when the depot was already cached while stops still needed pins.
- Fixed meal timer unexpectedly resetting after recording each stop.
- Fixed orphaned PDF reports outliving retention/delete by centralizing report cleanup in `SheetRepository` (`discard`, `purgeRunsBefore`, `deleteAllRuns`), and named exported PDFs `<delivery-date>-<route-name>.pdf` inside per-run report directories.
- Fixed PDF `Meal out` column truncation and unguarded header text, empty-map 4-second `captureMap` delay (added `makingPdf` busy state), and unnumbered initial `RunMap` markers.
- Replaced deprecated `Locale` constructor, deprecated `maps-compose` marker/drag APIs, and deprecated 2-arg `CancellableContinuation.resume`.

## [1.0.0] - 2026-12-12

### Added
- Initial release (`M1`–`M7`): on-device ML Kit document scan & OCR, pure-Kotlin sheet parser (`:parser`), Review screen with Room persistence, Google Places/Routes planning & map, foreground-service Delivery mode with 10 km/h GPS speed lock, Summary export, Settings, retention purge, and daily Google request cap.
