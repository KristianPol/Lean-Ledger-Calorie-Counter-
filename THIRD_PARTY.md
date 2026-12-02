# Third-party components

LeanLedger's own code is under the MIT licence (`LICENSE`). It uses the following. Full licence texts are available from each project.

## Data

- **Open Food Facts** food and barcode data, https://openfoodfacts.org. Open Database License 1.0 (https://opendatacommons.org/licenses/odbl/1-0/), contents under the Database Contents Licence (https://opendatacommons.org/licenses/dbcl/1-0/). The app credits Open Food Facts and keeps results only on your device.

## Android app

- **Material Components for Android** (`com.google.android.material:material` 1.14.0), Apache License 2.0, https://github.com/material-components/material-components-android.
- **AndroidX libraries** (pulled in by Material Components), Apache License 2.0, https://developer.android.com/jetpack/androidx.
- **Google Play services code scanner** (`com.google.android.gms:play-services-code-scanner` 16.1.0), uses ML Kit. Provided under Google's terms: https://developers.google.com/ml-kit/terms. It is not open source.
- **Health Connect** is part of Android and is used read-only for step counts.
- The Android icons are drawn for this project.

## Web app

- **ZXing for JavaScript** (`@zxing/library` 0.21.3) for camera barcode scanning. Based on ZXing, Apache License 2.0, https://github.com/zxing-js/library. The package metadata lists MIT.
- **Vite** and **Vitest** are used to build and test the web app (MIT). Their small runtime helpers may be included in the built files.

## Test tools

- JUnit 4 (Eclipse Public License 1.0) and org.json (public domain / JSON licence), used only by unit tests, not shipped in the app.
