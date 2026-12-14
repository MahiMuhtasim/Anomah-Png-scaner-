# PageLens — Book Text Scanner (OCR)

PageLens is an Android Jetpack Compose application that scans printed book pages using CameraX or the Android Photo Picker, extracts text for instant copy-paste and editing, and stores scan history locally on-device.

## Features
- **Live Camera Scanner (CameraX)** with tap-to-focus, torch toggle, and zero-permission Photo Picker import.
- **Hybrid OCR Engine**:
  - **AI (বাংলা + EN)**: Powered by Firebase AI Logic (`gemini-4-hydrogen` with `gemini-3.5-flash-lite` fallback) for accurate Bengali, English, and mixed-script book text extraction, summarization, and translation.
  - **Offline (EN)**: Powered by on-device Google ML Kit Text Recognition for instant offline English scanning.
- **Copy, Select & Edit**: One-tap full copy, long-press partial text selection, inline editing, Share sheet integration, and on-device Text-to-Speech.
- **Local Library**: Room database storage with search and mode filters.

## Building an APK

### From AI Studio
Open the **Settings** menu and choose **Generate APK / AAB** to export an installable APK directly.

### Via GitHub Actions
Push this repository to GitHub. The `.github/workflows/build-apk.yml` workflow automatically runs `./gradlew assembleDebug` and attaches `PageLens-debug-apk` (`app-debug.apk`) under the **Actions** tab.

### Locally
```bash
./gradlew assembleDebug
```
The generated APK will be located at `app/build/outputs/apk/debug/app-debug.apk`.
