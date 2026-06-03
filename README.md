# 解题助手 (OCR AI App)

基于 OCR 和 AI 的 Android 解题助手应用，支持拍照识别和悬浮窗截屏识别，通过 OpenAI 兼容接口调用大语言模型进行分析解答。

## 功能

- **拍照 OCR** — 调用相机拍照，使用 Google ML Kit 中文识别引擎提取图片中的文字
- **AI 解题** — 将识别的文字发送到 OpenAI 兼容的 Chat Completions API，获取分析解答
- **悬浮窗截屏** — 通过前台服务在任意界面截屏，框选区域后 OCR 识别，支持编辑文字后发送 AI
- **可配置 API** — 支持自定义 API 地址、密钥和模型名称，兼容各类 OpenAI 格式接口
- **请求日志** — 记录每次 API 请求的完整信息，支持复制到剪贴板便于调试

## 技术栈

| 类别 | 技术 |
|------|------|
| 语言 | Kotlin |
| 最低 SDK | API 26 (Android 8.0) |
| 目标 SDK | API 34 (Android 14) |
| UI | ViewBinding + Material Design |
| 相机 | CameraX 1.2.3 |
| OCR | Google ML Kit 中文文字识别 16.0.0 |
| 网络 | Retrofit 2.9.0 + OkHttp 4.12.0 |
| 协程 | kotlinx-coroutines-android 1.7.3 |
| 构建 | Gradle 8.2 + AGP 8.2.0 + Kotlin 1.9.20 |

## 项目结构

```
app/src/main/java/com/example/ocraiapp/
├── MainActivity.kt           # 主界面：拍照 → OCR → AI 分析
├── CameraActivity.kt         # 相机预览与拍照（CameraX）
├── ConfigActivity.kt         # API 配置表单
├── model/
│   ├── ApiConfig.kt          # API 配置数据类
│   └── ChatRequest.kt        # Chat Completions 请求/响应模型
├── network/
│   └── OpenAIApi.kt          # Retrofit API 接口定义
├── utils/
│   ├── ConfigManager.kt      # SharedPreferences 封装
│   ├── RetrofitClient.kt     # Retrofit 单例（OkHttp + 日志）
│   └── RequestLogger.kt      # 请求/响应日志拦截器
├── service/
│   ├── FloatingService.kt    # 悬浮按钮 + 截屏 OCR 前台服务
│   └── ScreenCaptureHelper.kt # 旧版截屏辅助类（未使用）
└── view/
    └── AreaSelectorView.kt   # 截图区域选择自定义控件
```

## 应用架构

```
相机拍照 / 屏幕截图
       ↓
  Bitmap 缩放（最大 1920px）
       ↓
  ML Kit 中文 OCR 识别
       ↓
  提取文字（可编辑）
       ↓
  OpenAI 兼容 API 调用
       ↓
  显示 AI 分析结果
```

## 构建与运行

项目内置 JDK 17（`jdk/jdk-17.0.2`），使用 Gradle Wrapper 构建。

### 环境要求

- Android Studio Hedgehog 或更新版本
- JDK 17
- Android SDK 34

### 常用命令

```bash
# 设置 JDK（Windows PowerShell）
$env:JAVA_HOME="D:\doc\testProject\ocrai\jdk\jdk-17.0.2"

# 编译
./gradlew assembleDebug

# 安装到设备
./gradlew installDebug

# 运行单元测试
./gradlew test

# 运行设备测试
./gradlew connectedAndroidTest

# Lint 检查
./gradlew lint
```

### 签名

Debug 构建使用内置调试密钥库（`app/debug.keystore`），别名 `androiddebugkey`，密码 `android`。

## 使用说明

### 1. 配置 API

首次使用需先配置 AI API：

1. 点击「配置API」
2. 填写 API Base URL（如 `https://api.openai.com`）
3. 填写 API Key
4. 填写模型名称（如 `gpt-4o`）
5. 点击保存

### 2. 拍照识别（主界面）

1. 点击「拍照」按钮
2. 拍摄需要识别的题目或文字
3. 等待 OCR 自动识别
4. 点击「发送给AI」获取解答

### 3. 悬浮窗截屏（任意界面）

1. 点击「开启悬浮按钮」，授予悬浮窗和截屏权限
2. 切换到任意应用
3. 点击屏幕上的悬浮按钮
4. 在截图上拖拽框选识别区域，点击「确认识别」
5. 识别结果可编辑修改
6. 点击「发送」获取 AI 解答
7. 长按悬浮按钮可停止服务

## 权限说明

| 权限 | 用途 |
|------|------|
| CAMERA | 相机拍照 |
| INTERNET | 网络请求 |
| SYSTEM_ALERT_WINDOW | 悬浮窗覆盖层 |
| FOREGROUND_SERVICE | 前台服务持久运行 |
| FOREGROUND_SERVICE_MEDIA_PROJECTION | 截屏前台服务 |

## 配置项

API 配置通过 `SharedPreferences` 持久化存储，位于 `ConfigManager` 中：

| 配置项 | 说明 | 示例 |
|--------|------|------|
| baseUrl | API 地址（自动补全 `https://` 和尾部 `/`） | `https://api.openai.com/` |
| apiKey | API 密钥 | `sk-xxx` |
| modelName | 模型名称 | `gpt-4o` |

## 依赖库

```kotlin
// CameraX
implementation("androidx.camera:camera-core:1.2.3")
implementation("androidx.camera:camera-camera2:1.2.3")
implementation("androidx.camera:camera-lifecycle:1.2.3")
implementation("androidx.camera:camera-view:1.2.3")

// ML Kit 中文 OCR
implementation("com.google.mlkit:text-recognition-chinese:16.0.0")

// Retrofit + OkHttp
implementation("com.squareup.retrofit2:retrofit:2.9.0")
implementation("com.squareup.retrofit2:converter-gson:2.9.0")
implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

// 协程
implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
```

## 注意事项

- 仅编译 `arm64-v8a` 架构，如需其他架构请修改 `app/build.gradle.kts` 中的 `abiFilters`
- ML Kit 中文识别模型首次使用时会自动下载
- 悬浮窗服务关闭后截图权限 token 会被清除，需重新授权
- API Key 以明文存储在 SharedPreferences 中，请妥善保管设备
