# MOW Route – project conventions

Unofficial personal volunteer tool (Meals on Wheels delivery). Not a Red Cross app: no Red Cross name or logos in the app.

- Package: `nz.volunteer.mowroute` (debug build suffix `.debug`)
- App name: "MOW Route"; log tag: `MOWRoute`
- Modules: `:app` (Android, Compose, Material 3, MVVM, manual DI), `:parser` (pure Kotlin, no Android deps)
- minSdk 26; compile/target latest stable SDK via version catalog
- JDK: use JDK 21 for Gradle (default system JDK is 25, untested with AGP)
- Build/install: `./gradlew installDebug`; tests: `./gradlew test`
- Launch: `adb shell am start -n nz.volunteer.mowroute.debug/nz.volunteer.mowroute.MainActivity`
- Gradle needs `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ANDROID_HOME=/root/android-sdk` in the shell.
- Screenshot: `adb exec-out screencap -p > screenshots/<milestone>-<screen>.png`
- Crash check: `adb logcat -s MOWRoute:* AndroidRuntime:E`

## Hard rules
- `secrets.properties` (contains the Maps key): never open, print, overwrite, move, or commit. Check only with `test -f secrets.properties && grep -c '^MAPS_API_KEY=' secrets.properties`.
- Never log or print the Maps API key. Never push sample sheets or client data anywhere.
- Client data (names, addresses, instructions, labels) stays on device. Only address strings/coordinates go to Google.
- Debug logs may include client data only behind `BuildConfig.DEBUG`. Release never logs client data.
- No analytics, crash-reporting or ad SDKs. `android:allowBackup="false"`.
- Git: remote is the private GitHub repo `mosfaqur/mow-route` (origin). `.gitignore` must exclude secrets, samples, screenshots, APKs and `parser/src/test/resources/real/` before any `git add`.
- Commit only when asked. No `Co-Authored-By` trailer or other AI attribution in commits, PRs or contributor metadata. Push only when asked.

## Parser notes
- Sample sheets: `samples/page66.jpg` (8 clients), `samples/page67.jpg` (5 clients + footer). Ground truth table is in the project brief.
- Printed text is the source of truth; handwriting (circled numbers, ticks, arrows, "route D", "Mohamed", etc.) must be rejected, not stored.
- Husband/wife pairs share an address and merge into one stop.

## Device notes
- Debug test images: `adb shell am` launch, then push to `/sdcard/Android/data/nz.volunteer.mowroute.debug/files/samples/`. Open "Load test images (debug)" once first so the app creates the folder (an adb-made folder is unreadable to the app).
- Debug OCR dumps live in app-private storage: `adb exec-out run-as nz.volunteer.mowroute.debug cat files/ocr-dumps/<name>.json`. `adb pull` will not work on them.
- Don't leave the phone's camera pointed at a real sheet while the scanner is open. An auto-capture will OCR it.
