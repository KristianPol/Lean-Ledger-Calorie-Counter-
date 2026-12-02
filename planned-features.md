# Planned features

Last updated: 2026-12-02. Current versions: Android 0.19 (not released yet), web app 0.1.0. See `CLAUDE.md` for the rules every feature must keep.

Size: S is a few hours, M is a day or two, L is more.

## 1. Finish what is half done

| Feature | Where | Size | Notes |
|---|---|---|---|
| Restyle the remaining screens in Material 3 Expressive | Android | M | Partly done in 0.19: wavy water and macro bars. Still plain: donut chart, setup quiz (`activity_quiz.xml`), chips, switches, text fields. The web app has not been restyled. |
| Test the web app on a real iPhone | Web | S | Install from Safari, offline start, backup and restore, update keeps data, camera scan. Required before friends rely on it. |
| Run the Expressive Android build on a phone | Android | S | The emulator did not boot, so nothing has been seen on a screen. |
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
| Per-meal calorie goals | M | Listed as "no" in `features.csv`. Decide how it works with a target that changes each day. |
| Multi-day logging (log one meal on several days) | S | In `features.csv`. |
| Net carbs mode | S | In `features.csv`. |
| Reminders for water, logging and backup | M | Android notifications are simple. On iPhone, web push needs a server, so skip it there. |
| Meal planner and grocery list | L | In `features.csv`. Needs a design first. |
| ~~Export to CSV on Android~~ | S | **Done.** In More, Backup card. |

## Legal (done 2026-12-02)
Privacy policy, terms and health disclaimer, third-party notices and security contact exist and are shown in both apps. Still open for the user: have a lawyer check them, confirm the minimum age, check that the name LeanLedger is free, and review the LICENSE choice (MIT now).

## 4. Ideas, not recommended yet

- **Sync between devices or accounts:** needs a server and breaks "data stays on the phone". Backup and restore covers moving data.
- **Voice logging, photo meal scan, AI coach:** Premium features in the original app, need an outside service and cost money.
- **Apple Health on iPhone:** not possible from a web app.

## Not done yet from the list above
Per-meal calorie goals (needs a design decision first), multi-day logging, net carbs mode, reminders and the meal planner. Everything marked done is untested on real devices.

## Order suggested

1. Section 1 (small items), so a phone and iPhone test happens before more features pile up.
2. Weight photos and the workout log on the web (section 2).
3. Diary notes, then per-meal goals (section 3).
