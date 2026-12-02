# LeanLedger: notes for Claude

Private calorie and macro tracker. Two apps share one backup format: a native Android app (`app/`) and a web app for iPhone (`web/`). Data stays on the device. No accounts, no server, no analytics. The only network calls are Open Food Facts lookups and the Android update check.

The git repo root is this folder. The parent folder (`../`) is not in the repo. It holds `build-log.md` (per-version history), `features.csv`, `recon.md`, `web-app-plan.md`.

## Layout
- `app/`: Kotlin, framework views built in code (not Compose), Material Components 1.14.0. Package `local.caloriecounter`. Tests in `app/src/test/`.
- `web/`: TypeScript, Vite, Vitest, no UI framework. Source in `web/src/`, static files in `web/public/`.
- `planned-features.md`: the prioritised list of what to build next. Update it when features ship.
- `.github/workflows/pages.yml`: runs web tests, builds, deploys `web/dist` to GitHub Pages. Pages source must stay "GitHub Actions". The root `index.html` is an old APK page and should be deleted, because a branch-based deploy would overwrite the app.
- Live site: https://kristianpol.github.io/Lean-Ledger-Calorie-Counter-/

## Commands
- Android: `./gradlew testDebugUnitTest assembleDebug` (`--offline` works). APK: `app/build/outputs/apk/debug/app-debug.apk`. SDK path is in `local.properties` (never commit it).
- Web: `cd web && npm test`, `npm run build`, `npm run dev`. Preview a build with `npx vite preview`. The service worker caches the old build on localhost, so unregister it and clear caches when testing a new build.

## Design
Use Material 3 Expressive for all UI, on both apps. Android: `AppTheme` extends `Theme.Material3Expressive.DayNight.NoActionBar`; colours in `res/values/colors.xml` and `values-night/`; cards 28 dp, buttons 56 dp, emphasized headings, wavy calorie ring. Water and macro bars and the quiz progress bar are wavy, the donut has rounded slices, chips are fully rounded and use the tertiary container, switches show a check, text fields are 16 dp rounded. The web app follows the same look (28 px cards, pill buttons, wavy ring and bars, tonal surfaces) in `web/src/style.css`. Neither has been checked on a real device.

## Legal files
`PRIVACY.md`, `TERMS.md`, `THIRD_PARTY.md`, `SECURITY.md` in the repo root are the single source. The web build imports them with `?raw` (`web/src/md.ts` renders them) and Gradle copies them into `app/src/main/assets/` (ignored by git) for `LegalActivity.kt`. Update them when a network host, a dependency or stored data changes, and keep the CSP and `THIRD_PARTY.md` in step. Not legal advice: the user should have them checked before wide release.

## Rules that must not be lost
- No calorie deficit for under-18s or a BMI under 18.5. Keep the deficit limits (a quarter of burn) and the 1500/1200 kcal floors.
- Fasting is off for under-18s and a BMI under 18.5, with the health warning.
- The adaptive calorie adjustment (Android only) needs its data minimums, change limits and user approval.
- Changing settings never rewrites past days. Each past day keeps a saved copy of its settings (`daySettings`).
- Dates use the phone's local date. In the web app never use `toISOString()`.
- Food names come from a public database: show them as plain text only. The web app builds DOM with `textContent` and has a strict Content Security Policy in `web/index.html`. Update the CSP when adding a network host. CSV export defuses cells starting with `= + - @`.
- Accept both `1.5` and `1,5` (`parseAmount`).
- Online food search runs only on submit, not on every letter.

## Data and backup
Both apps store the same names: `entries`, `exercises`, `foods`, `meals`, `favourites`, `goal`, `dayGoals`, `daySettings`, `deficit`, `correction`, `correctionDate`, `body`, `weights`, `water`, `waterGoal`, `steps`, `fastStart`, `fastHours`, `lastBackup`, `countTef`, plus `workouts`, `measurements`, `notes`, `netCarbs` and `mealGoals` (all in both apps; Android also has `reminders`) and Android-only `stepSource`. Backup is a ZIP with `data.json` (`app` is `local.caloriecounter`, `format` is 1) and `photos/`. Web keys starting with `_` are device-only and excluded from backups. Web storage is IndexedDB (`web/src/idb.ts`), read into memory at start and written through on every change. Photos are stored apart from the key-value data (`photos` store, `photos-safety` for the restore safety copy). Keep both readers strict: they must reject damaged files before replacing any data.

## Web app notes
- Stages 1 and 2 are done, plus custom foods, favourites, saved meals and recipes, copy meal, weekday and percent targets, weekly summary, weight trend, calories chart, CSV export, backup reminder and camera barcode scanning (ZXing, loaded on demand).
- Also built: progress photos with compare (stored in a separate IndexedDB store, shrunk to 1280 px JPEG, included in backups and in the restore safety copy), workout log with records, body measurements, adaptive calorie estimate with approval, diary notes.
- Also built, both apps: net carbs (display only, setting `netCarbs`), per-meal calorie goals (percent of the day's target, saved name `mealGoals`), copy an entry to other days. Android only: reminders (water, logging, backup; saved name `reminders`, alarms in `Reminders.kt`, re-set on app start and after boot). Web cannot do reminders on iPhone without a server.
- Not built: meal planner.
- The Android download button in More shows only on Android browsers. The APK is a copy at `web/public/LeanLedger.apk`, which `.gitignore` allows as an exception.
- iOS cannot read Apple Health, so steps are typed in. Real iPhone testing (install, offline, backup and restore, update keeps data) is required before telling friends to rely on it.

## Releasing an Android update
The app has an update button (More tab, `Updater.kt`, `UpdateUi.kt`). It reads the latest GitHub release of the repo and installs the `.apk` asset.
1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` (now 21 and "0.21", unreleased; 0.20 is the last release).
2. `./gradlew testDebugUnitTest assembleDebug`.
3. `gh release create v0.19 app/build/outputs/apk/debug/app-debug.apk#LeanLedger.apk --title "0.19"`. The tag must be higher than the installed `versionName`.
4. Optionally copy the APK to `web/public/LeanLedger.apk` for the website button. Each copy adds about 18 MB to git history.
5. Add a section to `../build-log.md`.

Signing: every release must be signed with the same key (`~/.android/debug.keystore` on this machine). A different key makes Android refuse the update, and users would have to uninstall and lose data. Back that file up before building anywhere else. Only publish a release when the user asks.

## Working agreements
- Commit, push, publish a release or deploy only when the user asks. Confirm before anything public.
- Say plainly what was and was not tested. The user confirmed Android 0.15 on a phone; later Android versions and the whole web app have not been run on real devices. The emulator in `~/.android/avd/tracker_test` did not boot in the last attempt.
- The remote still has `local.properties` and `build/reports/problems/problems-report.html` committed. Run `git rm --cached` on them.
