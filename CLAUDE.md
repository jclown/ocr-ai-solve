# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Development

- **Build**: `./gradlew assembleDebug`
- **Install to device**: `./gradlew installDebug`
- **Run unit tests**: `./gradlew test`
- **Run instrumented tests**: `./gradlew connectedAndroidTest`
- **Clean build**: `./gradlew clean`
- **Lint**: `./gradlew lint`

The project bundles JDK 17 (`jdk/jdk-17.0.2`). Set `JAVA_HOME` to this JDK if not auto-detected. Gradle wrapper is at `gradle/wrapper/` (Gradle 8.2).

Quick build (Windows PowerShell):
```powershell
$env:JAVA_HOME="D:\doc\testProject\ocrai\jdk\jdk-17.0.2"
Remove-Item -Recurse -Force "$env:USERPROFILE\.gradle\caches\transforms-3" -ErrorAction SilentlyContinue
.\gradlew.bat clean assembleDebug
```

## Architecture

This is an Android OCR + AI analysis app (package `com.example.ocraiapp`), built with Kotlin, targeting API 26-34. It uses ViewBinding for all layout access. Root project name: "OCR AI App".

**Data flow**: Camera/screenshot → OCR (Google ML Kit Chinese recognizer) → extracted text → OpenAI-compatible Chat Completions API → AI analysis displayed to user.

### Project structure

```
app/src/main/java/com/example/ocraiapp/
├── MainActivity.kt           # Launcher + camera → OCR → AI pipeline
├── CameraActivity.kt         # CameraX preview + photo capture
├── ConfigActivity.kt         # API config form (baseUrl, apiKey, modelName)
├── model/
│   ├── ApiConfig.kt          # Data class for API config
│   └── ChatRequest.kt        # ChatCompletionRequest, Message, ChatCompletionResponse, Choice
├── network/
│   └── OpenAIApi.kt          # Retrofit interface (POST v1/chat/completions)
├── utils/
│   ├── ConfigManager.kt      # SharedPreferences wrapper for API config
│   ├── RetrofitClient.kt     # Retrofit singleton with OkHttp logging
│   └── RequestLogger.kt      # OkHttp interceptor for request/response logging
├── service/
│   ├── FloatingService.kt    # Foreground service with floating button + window
│   └── ScreenCaptureHelper.kt # Legacy helper (UNUSED - can be removed)
└── view/
    └── AreaSelectorView.kt   # Custom view for screenshot area selection
```

### Key components

- **`MainActivity`** — Launcher activity. Orchestrates: camera launch → photo capture → ML Kit OCR → send text to AI API. Also manages floating window mode entry (overlay + media projection permission flow with token caching) and displays HTTP request logs in a dialog. Auto-restarts floating service via `onUserLeaveHint()` when app goes to background.

- **`CameraActivity`** — CameraX-based preview with back/front camera toggle. Captures photos to `cacheDir`, returns the file path via activity result intent. Uses `ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY`.

- **`FloatingService`** — Foreground service with a draggable floating button overlay. On tap: captures full screen via MediaProjection → shows `AreaSelectorView` for area selection → crops and OCRs the selected region → displays editable text in a floating result window → supports sending to AI. Includes pinch-to-zoom on area selection, 3-second capture timeout, and projection token caching. Long-press the floating button to stop the service.

- **`ConfigActivity`** — Form to save/load API config (base URL, API key, model name) via `SharedPreferences`. Auto-appends trailing slash to baseUrl.

- **`AreaSelectorView`** — Custom `View` that renders a semi-transparent mask over a screenshot with a clear rectangular selection area. Supports: drag to create selection, drag corners/edges to resize, drag inside to move, two-finger pinch to scale. Selection handles are rendered as filled circles at corners.

### Layers

- **`model/`** — Data classes in two files:
  - `ApiConfig.kt`: `ApiConfig` (baseUrl, apiKey, modelName)
  - `ChatRequest.kt`: `ChatCompletionRequest` (model, messages, max_tokens=2000), `Message` (role, content), `ChatCompletionResponse` (choices), `Choice` (message)
  - All kept by ProGuard via `-keep class com.example.ocraiapp.model.** { *; }`

- **`network/OpenAIApi`** — Retrofit interface with `chatCompletion` suspend function. POST to `v1/chat/completions` with Bearer auth header and `Content-Type: application/json`.

- **`utils/`**:
  - `ConfigManager` — Singleton wrapping `SharedPreferences` ("api_config"). Must call `init(context)` before use. Methods: `saveConfig()`, `getConfig()`, `isConfigured()`.
  - `RetrofitClient` — Singleton creating Retrofit instances. Auto-fixes baseUrl (adds `https://` prefix and trailing slash). 60s connect / 120s read / 60s write timeouts. Recreates Retrofit instance only when baseUrl changes.
  - `RequestLogger` — OkHttp interceptor + log buffer. Captures full request/response (headers, body, timing). Redacts Authorization header to first 15 chars. Truncates response body > 2000 chars. Log displayed via dialog in `MainActivity` with copy-to-clipboard support.

- **`ScreenCaptureHelper`** — Older helper for MediaProjection screen capture. **Not used** by `FloatingService` (the service does screen capture inline). Can be removed.

### Permissions & Services

Runtime permissions:
- `CAMERA` — requested before opening `CameraActivity`
- `SYSTEM_ALERT_WINDOW` — for floating button/window overlay
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PROJECTION` — for `FloatingService`

Also declared: `INTERNET`, `ACCESS_NETWORK_STATE`.

`FloatingService` is declared with `foregroundServiceType="mediaProjection"` in the manifest and runs in a foreground notification channel "悬浮窗服务".

### OCR pipeline

Both `MainActivity` and `FloatingService` use the same approach:
1. Bitmap scaled to max 1280px dimension (MainActivity) or 1920px (FloatingService), with 2x upscale for small crops < 800px
2. `InputImage.fromBitmap(bitmap, 0)` fed to `TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())`
3. Result via `addOnSuccessListener`/`addOnFailureListener`

### AI API call

**MainActivity.sendToAI()**: Uses `lifecycleScope.launch` (main-safe). Request: system prompt "你是一个解题助手，分析题目和类型给出正确答案", user message "问题：\n\n$extractedText", `max_tokens` default 2000.

**FloatingService.sendToAI()**: Uses `CoroutineScope(Dispatchers.IO).launch` + `withContext(Dispatchers.Main)` for UI updates. Request: system prompt "你是一个专业的解题助手，擅长数学（包括高等数学、线性代数、概率统计）和各学科题目。请根据OCR识别的文字内容，还原题目、分析解题思路并给出详细解答。注意OCR可能将数学符号识别错误（如∫→f、∑→E、√→V、²→2、→→→等），请根据上下文还原正确的数学表达。", user message "以下是通过OCR从图片中识别的文字（可能存在识别错误）：\n\n$text\n\n请还原题目并给出详细解答。", `max_tokens` 4096.

### MediaProjection token caching

`MainActivity` caches the MediaProjection `resultCode` and `Intent` in `SharedPreferences` ("projection_token"). `FloatingService` clears this cache when projection stops. `onUserLeaveHint()` uses the cached token to auto-restart the service.

### Debug signing

Debug builds use a checked-in keystore at `app/debug.keystore` (alias: `androiddebugkey`, password: `android`).

### Build configuration

- AGP 8.2.0, Kotlin 1.9.20, Gradle 8.2
- compileSdk 34, minSdk 26, targetSdk 34
- NDK ABI filter: `arm64-v8a` only
- ViewBinding enabled, Java 8 target
- Dependencies: CameraX 1.2.3, ML Kit Chinese OCR 16.0.0, Retrofit 2.9.0, OkHttp 4.12.0, Coroutines 1.7.3, Material 1.8.0
