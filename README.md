# Kagaz — free, ad-free document & QR scanner for Android

Kagaz ("paper") turns paper into clean PDFs, pulls text out of scans, and reads QR codes and barcodes.
Free forever: **no ads, no subscriptions, no account. Documents never leave the phone.**
Made by [NavGurukul](https://www.navgurukul.org/donate).

## Why this app
Document scanners and QR readers are among the most-installed utilities on Google Play, and the
leading ones are ad-heavy or push aggressive subscriptions (CamScanner was the #3 most-downloaded
Android productivity app in June 2024). Google now ships the hard parts — document edge detection,
cropping, filters, barcode decoding, OCR — as free on-device ML Kit libraries, so a high-quality
alternative needs no backend at all.

## Features
- **Scan documents** (camera or gallery import, up to 50 pages): auto edge detection, crop, rotate,
  filters, shadow/stain removal — saved as PDF + page images.
- **Documents library**: rename, delete, open PDF, share PDF or a single page as JPG.
- **Extract text (OCR)** from any scan, on-device; copy or share it.
- **Page editing**: reorder, remove, or extract pages into a new document (split); PDF is rebuilt on-device.
- **Merge** several documents into one (long-press to select).
- **Search** across titles *and* the text inside every scan (scans are OCR'd quietly in the background).
- **Hindi / Devanagari OCR** (हिन्दी, मराठी, नेपाली, संस्कृत) alongside English — pick in Settings.
- **Create QR codes**: text/link, Wi-Fi (guests join without typing), UPI payment QR for shops, phone.
- **Backup & restore** to one .zip via the system file picker — choose Google Drive to keep it in your own Drive,
  with no login and no internet permission in the app.
- **QR & barcode scanner**: links, Wi-Fi (shows network + password), contacts, phone, email, UPI,
  product codes. Searchable history kept only on the phone.
- **Send feedback** (Settings): opens the user's email app addressed to `kagaz-feedback@agentmail.to`
  (an AgentMail inbox), with app version and phone model if they keep that box ticked. No API key in the app.
- Onboarding carousel, brand theme, light and dark mode.

## Privacy by design
- Documents, recognised text and QR values never leave the device.
- Anonymous usage analytics (Google Analytics for Firebase) records events like `scan_document{pages}`;
  never content. Advertising ID, Android ID and ad personalisation are disabled in the manifest, and
  users can switch analytics off in Settings. See `Analytics.kt` for the rules.
- The scanning UIs run inside Google Play services, so Kagaz doesn't even need the `CAMERA` permission.
- All files live in app-private storage (`filesDir/docs/<id>/`). Nothing leaves the phone unless you share it.

## Tech
Kotlin · Jetpack Compose · Material 3 · ML Kit (Document Scanner, Code Scanner, Text Recognition Latin +
Devanagari via Google Play services) · ZXing core for QR generation · Android PdfDocument for PDF rebuilds. minSdk 26 (Android 8.0), targetSdk 35. No database: JSON metadata + files.

Requires a device with Google Play services. ML Kit modules download on first use (Play services does
this, not the app).

## Build
`app/google-services.json` (Firebase config) is optional: without it analytics is a no-op.

```bash
# needs JDK 17 and the Android SDK (ANDROID_HOME)
./gradlew testDebugUnitTest assembleDebug
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk (~2 MB)
```
Release signing reads `KAGAZ_KEYSTORE`, `KAGAZ_KEYSTORE_PASSWORD`, `KAGAZ_KEY_ALIAS`, `KAGAZ_KEY_PASSWORD`
from the environment (or `kagaz.*` Gradle properties). Without them, release builds are debug-signed.

## Checks
`.github/workflows/checks.yml` runs the unit and Robolectric tests and builds the debug app on every pull request and
every push to `main`. It needs no secrets.

## Play Store
`play/` holds the listing text, graphics, screenshots, privacy policy and data-safety answers.

## Project layout
```
app/src/main/java/org/kagaz/scanner/
  MainActivity.kt        navigation host
  AppViewModel.kt        state + IO
  data/DocStore.kt       document storage (PDF, pages, meta.json)
  data/QrHistory.kt      QR history (SharedPreferences JSON)
  data/Ocr.kt            ML Kit text recognition, cached per doc
  data/PdfBuilder.kt     rebuild PDFs from page images
  ui/Onboarding.kt       first-launch carousel
  ui/HomeScreen.kt       Documents (search, select, merge) + QR tabs, scanner launchers
  ui/DocumentScreen.kt   page viewer, share/open/OCR/rename/delete
  ui/PageEditorScreen.kt reorder / remove / extract pages
  ui/QrCreateScreen.kt   QR generator (text, Wi-Fi, UPI, phone)
  ui/SettingsScreen.kt   OCR language, backup/restore, about
  ui/FeedbackScreen.kt   feedback form -> email app -> AgentMail inbox
  ui/Util.kt, Theme.kt   helpers, Material 3 theme
  QuickActions.kt        widget, quick-settings tiles, shortcut intents
  Analytics.kt           anonymous usage events (no content, opt-out)
```

## Next ideas
- Password-protect PDFs (needs a PDF library such as PdfBox-Android; adds ~5 MB)
- Signatures / annotations on pages

## Licence
Copyright © 2026 NavGurukul Foundation for Social Welfare.

Kagaz is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License,
version 3, as published by the Free Software Foundation. It comes with no warranty. See [LICENSE](LICENSE).

The libraries it uses keep their own licences. Google's ML Kit and Firebase libraries, which Gradle downloads, are not
part of this repository and are not free software. The names "Kagaz" and "NavGurukul" and their logos are not covered
by the licence.
