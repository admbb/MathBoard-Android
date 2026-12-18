# MathBoard Studio v7.1.0 — Agent Handoff Package

## 1. Current State
- **Version**: `v7.1.0-gemini-popup-smx620` (`versionCode = 710`)
- **Target Device**: Samsung Galaxy Tab S10 FE+ Wi-Fi (`SM-X620`, `arm64-v8a`, 13.1" 2880×1800 90Hz, Exynos 1580, Android 15 / One UI 7)
- **SDK Config**: `minSdk = 29`, `targetSdk = 35`, `compileSdk = 36`, Java 17

## 2. Included Directories
- `native-app/`: Complete Android (Kotlin + Jetpack Compose + Material 3) + Rust (`rust-core/`) workspace, **including** prebuilt `arm64-v8a/libmathboard_core.so`, 20 bundled KaTeX TTF publication fonts (`assets/fonts/`), and 202 official offline GeoGebra 5.4 runtime files (`assets/geogebra/runtime/`). Ready to build offline without re-downloading assets!
- `repo/`: Original upstream GitHub repo (`admbb/mathboard-studio`, commit `7587995`) with `node_modules/` and build caches excluded for quick reference.

## 3. Architecture Highlights
- **90Hz Pure Native Canvas (`app/src/main/java/com/mathboard/nativeapp/canvas/MathBoardCanvasView.kt`)**: Zero WebView on handwriting surface; Rust `arm64-v8a` geometry/CAS engine (`rust-core/`); direct tap-to-select, drag-to-move, and bottom-right blue circular handle resize for Formula, Image, Graph, Video, and Text cards.
- **100% Unified Android Gemini Compose UI (`app/src/main/java/com/mathboard/nativeapp/ui/gemini/`)**:
  - `GeminiWorkspaceState.kt`: Shared Compose state + `AiWindowMode` (`DOCKED_RIGHT`, `FLOATING`, `FULLSCREEN`, `MINIMIZED`).
  - `GeminiWorkspaceChrome.kt`: Floating top/bottom toolbars (direct Arrow, Move, prominent `+ 插入` hub), 14 Material 3 `ModalBottomSheet`s, and `GeminiWindowHost` (default Right-Docked resizable split panel + Samsung One UI draggable/resizable pop-up floating window + draggable minimized AGSL sparkle bubble + fullscreen; outside touches pass through to canvas).
  - `GeminiAssistantSheet.kt`: Full 4-stage Android Gemini Orca AI (Dynamic Color, Edge-to-Edge, `imePadding`, 32ms Flow-throttled SSE streaming, block-level Markdown + KaTeX math renderer with per-chunk fade-in, AGSL `RuntimeShader` aurora border, multimodal canvas/selection attachments, `AudioRecord` 16kHz live waveform sheet, `VoiceInteractionService`).
- **Offline GeoGebra 5.4 (`GeoGebraSidebarController.kt`)**: Served locally via `androidx.webkit.WebViewAssetLoader` from `assets/geogebra/runtime/`.

## 4. Quick Build & Sign Commands
```bash
cd native-app
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=/home/spark/android-sdk
./gradlew testDebugUnitTest assembleRelease --no-daemon

# Align & Sign (v3 scheme)
$ANDROID_HOME/build-tools/35.0.0/zipalign -P 16 -f 4   app/build/outputs/apk/release/app-release-unsigned.apk   MathBoard-aligned.apk
$ANDROID_HOME/build-tools/35.0.0/apksigner sign   --ks <your.jks> --out MathBoard-signed.apk MathBoard-aligned.apk
pwsh -File ./verify-apk.ps1 MathBoard-signed.apk
```
