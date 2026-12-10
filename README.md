# LeanLedger

LeanLedger is a private calorie and macro tracker. It runs as a native Android app and as a web app for iPhone. All data stays on your phone. There are no accounts, no server, no ads and no analytics.

## Screenshots

Android app:

<p>
  <img src="docs/android-home.png" width="180" alt="Home: calories left, ring and energy breakdown">
  <img src="docs/android-diary.png" width="180" alt="Diary with running balance per food">
  <img src="docs/android-log.png" width="180" alt="Log food: search, scan a barcode, quick add">
  <img src="docs/android-progress.png" width="180" alt="Progress: weight trend and workout log">
  <img src="docs/android-home-dark.png" width="180" alt="Home in dark mode">
  <img src="docs/android-demo.gif" width="180" alt="Logging a food and watching the balance update">
</p>

Web app (iPhone and other browsers):

<p>
  <img src="docs/home.png" width="180" alt="Web home: calories left, ring, macros and the water tile">
  <img src="docs/diary.png" width="180" alt="Web food diary: day switcher and a card per meal">
  <img src="docs/add-food.png" width="180" alt="Add food: meal chips, the macro donut and the share of the day's targets">
  <img src="docs/workout.png" width="180" alt="Workout: the set table with the previous result">
</p>

## What it does

**Targets**
- A short setup quiz estimates your calories and macros from your sex, age, height, weight, activity and goal (lose, maintain or gain), using the Mifflin-St Jeor equation.
- You can edit the targets by hand, or set them as percentages or per weekday (Android).
- When you choose weight loss, the daily target is the quiz's number for a typical day. It goes higher when what you burn (resting calories × 1.2 for digestion and daily movement, plus exercise and steps) minus your chosen deficit is above it. The deficit is limited to a quarter of your burn, and the target never drops below a minimum.
- Under-18s and people with a BMI under 18.5 never get a calorie deficit.
- Past days keep the settings they had, so changing a goal never rewrites history.

**Logging food**
- Search foods by name using the Open Food Facts database, with ranked results that ignore accents and word order. Found foods are saved for offline use.
- Recent and often-logged foods, plus a list of common foods for each meal.
- Look up a barcode with the camera or by typing the digits.
- Quick Add for calories and macros without a food.
- Choose servings or grams and a meal, with a live preview. Edit, delete and undo entries.
- Android also has custom foods, saved meals, recipes, favourites and copying a meal from another day.

**Tracking**
- Daily diary with a calorie ring and protein, carb and fat bars.
- Water with a daily goal.
- Manual exercise logging, with calories estimated from the activity and your weight. A warning appears when an exercise is probably already counted in your steps.
- Steps: typed in on the web, and read from Health Connect on Android.
- Logging streak and a fasting timer (12, 14 or 16 hours). Fasting is switched off for under-18s and a BMI under 18.5.
- Weight log with a chart.
- Android also has a workout log with personal records and estimated one-rep max, body measurements, progress photos, a weekly summary, a weight trend, and an optional calorie adjustment estimated from your weight trend.
- A short note for each day, a share of your calories for each meal, and a net carbs view.
- Copy an entry to other days. Android also has daily reminders for water, logging and backups.
- Share your diary as plain text, or export it as CSV.

**Your data**
- Everything is stored on the device.
- Export one backup ZIP and restore it later. Restore checks the whole file first and keeps a safety copy you can undo to. The web and Android apps use the same backup format.

## Android app

Native Kotlin with Material 3. Source is in `app/`.

    ./gradlew testDebugUnitTest assembleRelease

The APK is at `app/build/outputs/apk/release/app-release.apk`. You need the Android SDK, set in `local.properties`.

## Web app (iPhone and other browsers)

A Progressive Web App in `web/`, written in TypeScript with Vite. It has no UI framework. It does not read Apple Health, so steps are typed in. It has the same weight photos, workout log, body measurements, adaptive estimate and notes as the Android app. It does not have Health Connect steps.

The web app has four tabs: **Home** (today's calories left, macros, water and the streak), **Workout** (start a session, personal records, your workouts), **Food** (the diary, one card per meal) and **Profile** (targets, measurements, legal and backup). Logging food and running a workout are full-screen flows opened from those tabs.

    cd web
    npm install
    npm test
    npm run dev

Open `http://localhost:5173/dev/phone.html` to see the app in a 390 × 844 phone frame on a desktop, which is handy for checking the mobile layout.

On an iPhone, open the site in Safari, tap Share, then Add to Home Screen, and enter your data from the Home Screen icon. Clearing website data can erase it, so export a backup regularly.

Pushes to `main` that change `web/` are built and published to GitHub Pages by `.github/workflows/pages.yml`.

## Policies

[Privacy policy](PRIVACY.md), [terms and health disclaimer](TERMS.md), [third-party licences](THIRD_PARTY.md) and [security contact](SECURITY.md). The Android app shows them under Legal and privacy in the More tab; the web app shows them under Profile.

## Notes

- The numbers are estimates and not medical advice.
- Food data comes from [Open Food Facts](https://openfoodfacts.org) under the Open Database License. The only thing sent from your phone is the food search or barcode you type.
