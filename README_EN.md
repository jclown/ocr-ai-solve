# 解题助手 (OCR AI Assistant)

An Android app that captures text from camera photos or screenshots using Google ML Kit OCR, then analyzes the content with an OpenAI-compatible Chat Completions API. Designed for solving math and other academic problems.

## Features

- **Camera OCR**: Take a photo, extract Chinese/English text via ML Kit, edit if needed
- **Floating screenshot OCR**: Tap a floating bubble to capture any screen, select a region, and extract text — works in any app
- **AI analysis**: Send extracted text to any OpenAI-compatible API (GPT-4, GPT-4o, local LLMs, etc.) for detailed solution analysis
- **Configurable API**: Set your own API endpoint, key, and model name
- **Request logging**: View full HTTP request/response details for debugging
- **Area selection**: Precise rectangular area selection on screenshots with drag, resize, and pinch-to-zoom

## Requirements

- Android 8.0 (API 26) or higher
- Camera permission (for photo mode)
- Overlay permission (for floating window mode)
- An OpenAI-compatible API endpoint (e.g., OpenAI, Azure OpenAI, local LLM)

## Quick Start

1. **Build & install**:
   ```bash
   ./gradlew assembleDebug
   ./gradlew installDebug
   ```

2. **Configure API**: Open the app → tap "配置API" → enter your API base URL, key, and model name → save

3. **Take a photo**: Tap "拍照" → capture → OCR runs automatically → tap "发送给AI" to analyze

4. **Floating mode**: Tap "开启悬浮按钮" → grant overlay + screen capture permissions → a floating camera icon appears → tap it in any app to capture and OCR

## Development

### Tech Stack

- **Language**: Kotlin
- **UI**: ViewBinding, Material Components
- **Camera**: CameraX
- **OCR**: Google ML Kit Chinese Text Recognition
- **Networking**: Retrofit 2 + OkHttp 4 + Gson
- **Async**: Kotlin Coroutines
- **Build**: Gradle 8.2, AGP 8.2.0

### Project Structure

```
app/src/main/java/com/example/ocraiapp/
├── MainActivity.kt           # Main screen: camera → OCR → AI
├── CameraActivity.kt         # Camera preview + photo capture
├── ConfigActivity.kt         # API configuration form
├── model/
│   ├── ApiConfig.kt          # API config data class
│   └── ChatRequest.kt        # Chat API request/response models
├── network/
│   └── OpenAIApi.kt          # Retrofit API interface
├── utils/
│   ├── ConfigManager.kt      # SharedPreferences wrapper
│   ├── RetrofitClient.kt     # Retrofit singleton
│   └── RequestLogger.kt      # HTTP request/response logger
├── service/
│   ├── FloatingService.kt    # Floating window foreground service
│   └── ScreenCaptureHelper.kt # Legacy helper (unused)
└── view/
    └── AreaSelectorView.kt   # Custom screenshot area selector
```

### Building

The project bundles JDK 17 at `jdk/jdk-17.0.2`. On Windows:

```powershell
$env:JAVA_HOME="D:\doc\testProject\ocrai\jdk\jdk-17.0.2"
.\gradlew.bat clean assembleDebug
```

On Linux/macOS:
```bash
export JAVA_HOME="./jdk/jdk-17.0.2"
./gradlew clean assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`

### Configuration

API settings are stored in `SharedPreferences` and persist across restarts:
- **Base URL**: Your API endpoint (auto-prefixed with `https://` if needed)
- **API Key**: Bearer token for authentication
- **Model Name**: e.g., `gpt-4o`, `gpt-4`, `deepseek-chat`

## Permissions

| Permission | Purpose |
|---|---|
| `CAMERA` | Take photos for OCR |
| `INTERNET` | Call AI API |
| `SYSTEM_ALERT_WINDOW` | Show floating button/window overlay |
| `FOREGROUND_SERVICE` | Keep floating service running |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Screen capture in floating mode |

## License

This is a personal/educational project. Use at your own discretion.
