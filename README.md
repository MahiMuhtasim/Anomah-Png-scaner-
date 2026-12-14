# Anomah Lens (MA001) — Offline Book Text Scanner

Anomah Lens is an Android Jetpack Compose application that scans printed Bengali and English book pages **100% offline** using CameraX or the Android Photo Picker, preserves book-faithful line & paragraph formatting for instant copy-paste, and includes optional online AI tools for proofreading, summarization, and translation.

## Features
- **100% Offline Book Scanning** (No internet or API keys required):
  - **বাংলা + EN (`ben+eng`)**: On-device Tesseract OCR with contrast enhancement for mixed Bengali & English pages.
  - **শুধু বাংলা (`ben`)**: On-device Tesseract OCR tuned for Bengali books.
  - **ইংরেজি (`English`)**: On-device Google ML Kit Text Recognition with custom book-layout formatting (preserves line breaks, paragraph gaps, indentation, and multi-column reading order).
- **Copy, Select, Edit & Listen**: One-tap Copy All, long-press partial text selection, inline editor, Share sheet, and on-device Text-to-Speech.
- **Online AI Helpers (Optional)**: Summarize and Translate (`BN ↔ EN`) via Firebase AI Logic when internet and Firebase config are available.
- **Local Library**: Room database storage with search and language filters.

## Building an APK

### From AI Studio
Open the **Settings** menu and choose **Generate APK / AAB** to export an installable APK directly.

### Via GitHub Actions
Push this repository to GitHub. The `.github/workflows/build-apk.yml` workflow builds `app-debug.apk` automatically under the **Actions** tab.
- Offline Bengali & English scanning works out of the box with zero configuration.
- To also enable online **Summarize** & **Translate** in GitHub builds, add your `app/google-services.json` contents as a GitHub Actions Secret named `GOOGLE_SERVICES_JSON`.
