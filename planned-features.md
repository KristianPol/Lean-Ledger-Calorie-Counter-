# Planned features

Last updated: 2026-12-03. Current versions: Android 0.23 (released), web app 0.1.0. See `CLAUDE.md` for the rules every feature must keep.

Size: S is a few hours, M is a day or two, L is more.

## 1. Finish what is half done

| Feature | Where | Size | Notes |
|---|---|---|---|
| ~~Restyle the remaining screens in Material 3 Expressive~~ | Both | M | **Done in 0.21**, not seen on a device. Donut, quiz bar, chips, switches, text fields on Android; the whole web app. |
| Test the web app on a real iPhone | Web | S | Install from Safari, offline start, backup and restore, update keeps data, camera scan. Required before friends rely on it. |
| ~~Run the Expressive Android build on a phone~~ | Android | S | **Done.** User tested on a phone (before 0.24). |
| Delete the old root `index.html` and untrack `local.properties` and the problems report | Repo | S | **Done locally, staged.** Needs a commit and push. |
| Make the first release `v0.19` so the in-app update button has something to find | Android | S | Version bumped to 0.19. The release itself is not made: back up `~/.android/debug.keystore`, then run the `gh release create` step in `CLAUDE.md`. |

## 2. Bring the web app level with Android

| Feature | Size | Notes |
|---|---|---|
| ~~Weight photos and side-by-side comparison~~ | M | **Done on web.**  The backup format already has `photos/`. Store images in IndexedDB, add them to the web backup writer and reader. |
| ~~Workout log, personal records, estimated one-rep max~~ | M | **Done on web.**  Port `Training.kt` and `TrainingTest.kt` first, then the screens. Data name `workouts`. |
| ~~Body measurements~~ | S | **Done on web.**  Data name `measurements`. |
| ~~Adaptive calorie estimate with approval~~ | M | **Done on web.**  Port the rest of `Insights.kt` (`estimateMaintenance`, `nextCorrection`) and its tests. Keep the data minimums and change limits. |

## 3. New for both apps

| Feature | Size | Notes |
|---|---|---|
| ~~Diary notes per day~~ | S | **Done on both.**  New saved name `notes`. Both backup readers must accept it, and older apps must ignore it safely. |
| ~~Per-meal calorie goals~~ | M | **Done on both.** A percent of the day's calorie target per meal, so it follows daily changes. |
| ~~Multi-day logging~~ | S | **Done on both.** "Copy to other days" in the entry editor, a week back to a week ahead. |
| ~~Net carbs mode~~ | S | **Done on both.** Display only; the carb target is unchanged. |
| ~~Reminders for water, logging and backup~~ | M | **Done on Android (0.21).**  Android notifications are simple. On iPhone, web push needs a server, so skip it there. |
| Meal planner and grocery list | L | In `features.csv`. Needs a design first. |
| ~~Export to CSV on Android~~ | S | **Done.** In More, Backup card. |

## Legal (done 2026-12-02)
Privacy policy, terms and health disclaimer, third-party notices and security contact exist and are shown in both apps. Still open for the user: have a lawyer check them, confirm the minimum age, check that the name LeanLedger is free, and review the LICENSE choice (MIT now).

## Apple Health on iPhone (future)

A web app cannot read Apple Health: Apple only offers HealthKit to native apps. Options, cheapest first:

| Option | Size | Notes |
|---|---|---|
| iOS Shortcut that passes daily steps to the web app | S | **Paste steps button done in 0.24** (a Shortcut copies the sum; a URL would open Safari, whose storage the installed app does not share). Original idea: a Shortcuts automation (for example daily at 21:00) sums the day's steps and opens the web app with the number. The app reads it on start, validates it (whole number, 0 to 200000), saves it as that day's `steps` and clears the URL. Pass it in the URL fragment (`#steps=8421`), never the query string, because a query string reaches GitHub's server logs and breaks "data stays on the phone". Each friend sets it up once (about 5 minutes). Needs a short setup guide in More. |
| Import Apple Health's `export.zip` | M | Health app, Profile, Export All Health Data. Read steps, weight and workouts in the browser with nothing uploaded. Manual, and the XML can be hundreds of MB, so it needs streaming parsing. |
| Native iOS app, or the web app wrapped with Capacitor and a HealthKit plugin | L | Full, continuous access. Needs a Mac with Xcode and a $99 a year Apple Developer account to share through TestFlight (a free account only allows 7-day installs on your own device). Only worth it if friends use the app continuously. |

## 4. Ideas, not recommended yet

- **Sync between devices or accounts:** needs a server and breaks "data stays on the phone". Backup and restore covers moving data.
- **Voice logging, photo meal scan, AI coach:** Premium features in the original app, need an outside service and cost money.

## Not done yet from the list above
The meal planner and grocery list. Everything marked done is untested on real devices.

## Order suggested

1. Section 1 (small items), so a phone and iPhone test happens before more features pile up.
2. Weight photos and the workout log on the web (section 2).
3. Diary notes, then per-meal goals (section 3).
