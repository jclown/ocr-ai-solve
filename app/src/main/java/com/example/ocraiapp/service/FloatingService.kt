package com.example.ocraiapp.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.view.inputmethod.InputMethodManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.ocraiapp.databinding.AreaSelectorBinding
import com.example.ocraiapp.databinding.FloatingButtonBinding
import com.example.ocraiapp.databinding.FloatingWindowBinding
import com.example.ocraiapp.model.ChatCompletionRequest
import com.example.ocraiapp.model.Message
import com.example.ocraiapp.utils.ConfigManager
import com.example.ocraiapp.utils.RetrofitClient
import com.example.ocraiapp.view.AreaSelectorView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class FloatingService : Service() {
    private val TAG = "FloatingService"
    private val CHANNEL_ID = "floating_service_channel"
    private val NOTIFICATION_ID = 1001

    private var windowManager: WindowManager? = null
    private var floatingBtnView: View? = null
    private var floatingWindowView: View? = null
    private var mediaProjection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var isWindowShowing = false
    private var isCapturing = false

    private var resultCode: Int = 0
    private var resultData: Intent? = null

    private var btnBinding: FloatingButtonBinding? = null
    private var winBinding: FloatingWindowBinding? = null
    private var btnParams: WindowManager.LayoutParams? = null
    private var winParams: WindowManager.LayoutParams? = null

    private var selectorView: View? = null
    private var selectorParams: WindowManager.LayoutParams? = null
    private var selectorBinding: AreaSelectorBinding? = null
    private var fullScreenBitmap: Bitmap? = null

    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ConfigManager.init(this)
        createNotificationChannel()

        captureThread = HandlerThread("CaptureThread").apply { start() }
        captureHandler = Handler(captureThread!!.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopSelf()
            return START_NOT_STICKY
        }

        val newResultCode = intent?.getIntExtra("resultCode", 0) ?: 0
        val newResultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("resultData", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra("resultData")
        }

        val notification = createNotification()
        startForeground(NOTIFICATION_ID, notification)

        if (newResultData != null && mediaProjection == null) {
            resultCode = newResultCode
            resultData = newResultData
            initMediaProjection()
        }

        if (floatingBtnView == null) {
            showFloatingButton()
        }

        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "悬浮窗服务",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "截屏OCR悬浮窗服务"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("OCR AI 助手")
            .setContentText("悬浮窗运行中，点击悬浮按钮截屏识别")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun initMediaProjection() {
        try {
            val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = projectionManager.getMediaProjection(resultCode, resultData!!)
            projectionCallback = object : MediaProjection.Callback() {
                override fun onStop() {
                    Log.d(TAG, "MediaProjection stopped")
                    releaseCaptureResources()
                    mediaProjection = null
                    clearCachedProjectionToken()
                }
            }
            mp.registerCallback(projectionCallback!!, captureHandler!!)
            mediaProjection = mp
            Log.d(TAG, "MediaProjection initialized successfully")
        } catch (e: Exception) {
            Log.e(TAG, "MediaProjection init failed", e)
            mediaProjection = null
            clearCachedProjectionToken()
        }
    }

    private fun clearCachedProjectionToken() {
        getSharedPreferences("projection_token", MODE_PRIVATE).edit().clear().apply()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingButton() {
        btnBinding = FloatingButtonBinding.inflate(android.view.LayoutInflater.from(this))
        floatingBtnView = btnBinding!!.root

        btnParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 300
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false
        var downTime = 0L

        floatingBtnView!!.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = btnParams!!.x
                    initialY = btnParams!!.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    downTime = System.currentTimeMillis()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        isDragging = true
                        btnParams!!.x = initialX + dx.toInt()
                        btnParams!!.y = initialY + dy.toInt()
                        windowManager?.updateViewLayout(floatingBtnView, btnParams)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val elapsed = System.currentTimeMillis() - downTime
                    if (!isDragging && elapsed < 500) {
                        Log.d(TAG, "Floating button clicked!")
                        onFloatingButtonClick()
                    } else if (!isDragging && elapsed >= 800) {
                        Log.d(TAG, "Floating button long pressed, stopping service")
                        stopSelf()
                    }
                    v.performClick()
                }
            }
            true
        }

        windowManager?.addView(floatingBtnView, btnParams)
        Log.d(TAG, "Floating button added to window")
    }

    private fun onFloatingButtonClick() {
        if (isWindowShowing) {
            Log.d(TAG, "Window already showing, skip")
            return
        }
        if (isCapturing) {
            Log.d(TAG, "Already capturing, skip")
            return
        }

        val mp = mediaProjection
        if (mp == null) {
            Log.e(TAG, "MediaProjection is null, cannot capture")
            mainHandler.post { showResultWindow("截屏权限已失效，请重新打开App") }
            return
        }

        isCapturing = true
        Log.d(TAG, "Starting screen capture...")

        floatingBtnView?.let {
            try {
                it.visibility = View.INVISIBLE
                windowManager?.updateViewLayout(it, btnParams)
            } catch (_: Exception) {}
        }

        mainHandler.postDelayed({
            try {
                captureScreen()
            } catch (e: Exception) {
                Log.e(TAG, "Screen capture exception", e)
                isCapturing = false
                showFloatingBtn()
                mainHandler.post { showResultWindow("截屏失败: ${e.message}") }
            }
        }, 100)
    }

    private fun showFloatingBtn() {
        floatingBtnView?.let {
            try {
                it.visibility = View.VISIBLE
                windowManager?.updateViewLayout(it, btnParams)
            } catch (_: Exception) {}
        }
    }

    private fun captureScreen() {
        val mp = mediaProjection ?: run {
            isCapturing = false
            showFloatingBtn()
            return
        }

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.getMetrics(metrics)
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        val needRecreate = virtualDisplay == null || imageReader == null ||
                imageReader!!.width != width || imageReader!!.height != height

        if (needRecreate) {
            releaseCaptureResources()
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            virtualDisplay = mp.createVirtualDisplay(
                "ScreenCapture",
                width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null, null
            )
        } else {
            drainImageReader()
        }

        var captured = false

        val timeoutRunnable = Runnable {
            if (!captured) {
                captured = true
                Log.e(TAG, "Screen capture timeout")
                imageReader?.setOnImageAvailableListener(null, null)
                isCapturing = false
                showFloatingBtn()
                mainHandler.post { showResultWindow("截屏超时，请重试") }
            }
        }
        captureHandler?.postDelayed(timeoutRunnable, 3000)

        imageReader?.setOnImageAvailableListener({ reader ->
            if (captured) return@setOnImageAvailableListener
            try {
                val image: Image? = reader.acquireLatestImage()
                if (image == null) return@setOnImageAvailableListener

                captured = true
                captureHandler?.removeCallbacks(timeoutRunnable)
                imageReader?.setOnImageAvailableListener(null, null)

                val planes = image.planes
                val buffer = planes[0].buffer
                val pixelStride = planes[0].pixelStride
                val rowStride = planes[0].rowStride
                val rowPadding = rowStride - pixelStride * width

                val bitmapWidth = width + rowPadding / pixelStride
                val bitmap = Bitmap.createBitmap(bitmapWidth, height, Bitmap.Config.ARGB_8888)
                bitmap.copyPixelsFromBuffer(buffer)
                image.close()

                val croppedBitmap = if (rowPadding != 0) {
                    Bitmap.createBitmap(bitmap, 0, 0, width, height)
                } else {
                    bitmap
                }

                Log.d(TAG, "Screenshot captured: ${croppedBitmap.width}x${croppedBitmap.height}")

                mainHandler.post {
                    isCapturing = false
                    showAreaSelector(croppedBitmap)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Image processing error", e)
                captured = true
                captureHandler?.removeCallbacks(timeoutRunnable)
                imageReader?.setOnImageAvailableListener(null, null)
                mainHandler.post {
                    isCapturing = false
                    showFloatingBtn()
                    showResultWindow("截屏处理失败: ${e.message}")
                }
            }
        }, captureHandler)
    }

    private fun drainImageReader() {
        try {
            while (true) {
                val img = imageReader?.acquireLatestImage() ?: break
                img.close()
            }
        } catch (_: Exception) {}
    }

    private fun releaseCaptureResources() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {}
        virtualDisplay = null
        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {}
        imageReader = null
    }

    private fun scaleBitmap(bitmap: Bitmap): Bitmap {
        val maxDimension = 1920
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDimension && height <= maxDimension) {
            // upscale small crops for better OCR on math formulas
            if (width < 800 && height < 800) {
                val scale = 2f
                return Bitmap.createScaledBitmap(bitmap, (width * scale).toInt(), (height * scale).toInt(), true)
            }
            return bitmap
        }
        val ratio = Math.min(maxDimension.toDouble() / width, maxDimension.toDouble() / height)
        return Bitmap.createScaledBitmap(bitmap, (width * ratio).toInt(), (height * ratio).toInt(), true)
    }

    private fun recognizeText(bitmap: Bitmap) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val text = visionText.text
                Log.d(TAG, "OCR result length: ${text.length}")
                mainHandler.post {
                    showFloatingBtn()
                    showResultWindow(if (text.isEmpty()) "未识别到文字" else text)
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "OCR failed", e)
                mainHandler.post {
                    showFloatingBtn()
                    showResultWindow("识别失败: ${e.message}")
                }
            }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showAreaSelector(bitmap: Bitmap) {
        removeSelectorView()
        fullScreenBitmap = bitmap

        selectorBinding = AreaSelectorBinding.inflate(android.view.LayoutInflater.from(this))
        selectorView = selectorBinding!!.root

        selectorBinding!!.ivScreenshot.setImageBitmap(bitmap)

        selectorParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        selectorBinding!!.areaSelector.setOnAreaSelectedListener { hasSelection ->
            if (hasSelection) {
                selectorBinding!!.tvSelectorHint.text = "拖拽角点调整，点击确认识别"
            } else {
                selectorBinding!!.tvSelectorHint.text = "拖拽选择识别区域"
            }
        }

        selectorBinding!!.tvSelectorCancel.setOnClickListener {
            removeSelectorView()
            fullScreenBitmap?.recycle()
            fullScreenBitmap = null
            showFloatingBtn()
        }

        selectorBinding!!.tvSelectorConfirm.setOnClickListener {
            val rect = selectorBinding!!.areaSelector.getSelectionRect()
            if (rect != null) {
                cropAndRecognize(rect)
            }
        }

        windowManager?.addView(selectorView, selectorParams)
    }

    private fun cropAndRecognize(rect: android.graphics.Rect) {
        val bmp = fullScreenBitmap
        if (bmp == null || bmp.isRecycled) {
            removeSelectorView()
            showFloatingBtn()
            showResultWindow("截图数据已丢失")
            return
        }

        val safeLeft = rect.left.coerceIn(0, bmp.width)
        val safeTop = rect.top.coerceIn(0, bmp.height)
        val safeRight = rect.right.coerceIn(0, bmp.width)
        val safeBottom = rect.bottom.coerceIn(0, bmp.height)
        val cropWidth = safeRight - safeLeft
        val cropHeight = safeBottom - safeTop

        if (cropWidth < 10 || cropHeight < 10) {
            removeSelectorView()
            fullScreenBitmap?.recycle()
            fullScreenBitmap = null
            showFloatingBtn()
            showResultWindow("选择区域太小，请重新选择")
            return
        }

        val cropped = Bitmap.createBitmap(bmp, safeLeft, safeTop, cropWidth, cropHeight)
        val scaled = scaleBitmap(cropped)

        removeSelectorView()
        fullScreenBitmap?.recycle()
        fullScreenBitmap = null

        recognizeText(scaled)
    }

    private fun removeSelectorView() {
        selectorView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {}
        }
        selectorView = null
        selectorBinding = null
        selectorParams = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showResultWindow(text: String) {
        if (floatingWindowView != null) {
            try {
                windowManager?.removeView(floatingWindowView)
            } catch (_: Exception) {}
            floatingWindowView = null
        }

        winBinding = FloatingWindowBinding.inflate(android.view.LayoutInflater.from(this))
        floatingWindowView = winBinding!!.root

        val displayMetrics = resources.displayMetrics
        val windowWidth = (displayMetrics.widthPixels * 0.85).toInt()

        val params = WindowManager.LayoutParams(
            windowWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        winParams = params

        winBinding!!.etFloatingText.setText(text)

        winBinding!!.etFloatingText.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                v.performClick()
                v.post { requestFocusAndShowKeyboard() }
            }
            false
        }

        winBinding!!.root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                clearFocusAndHideKeyboard()
            }
            false
        }

        winBinding!!.tvFloatingClose.setOnClickListener {
            removeFloatingWindow()
        }

        winBinding!!.tvFloatingHide.setOnClickListener {
            removeFloatingWindow()
        }

        winBinding!!.tvFloatingSend.setOnClickListener {
            sendToAI()
        }

        windowManager?.addView(floatingWindowView, params)
        isWindowShowing = true
    }

    private fun requestFocusAndShowKeyboard() {
        winParams?.let { p ->
            p.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
            p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            floatingWindowView?.let { windowManager?.updateViewLayout(it, p) }
        }
        winBinding?.etFloatingText?.requestFocus()
        mainHandler.postDelayed({
            winBinding?.etFloatingText?.let { et ->
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(et, 0)
            }
        }, 100)
    }

    private fun clearFocusAndHideKeyboard() {
        winBinding?.etFloatingText?.let { et ->
            et.clearFocus()
        }
        winParams?.let { p ->
            p.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
            p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
            floatingWindowView?.let { windowManager?.updateViewLayout(it, p) }
        }
    }

    private fun removeFloatingWindow() {
        winBinding?.etFloatingText?.clearFocus()
        winParams?.let { p ->
            p.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
            floatingWindowView?.let { windowManager?.updateViewLayout(it, p) }
        }
        floatingWindowView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {}
        }
        floatingWindowView = null
        winBinding = null
        isWindowShowing = false
    }

    private fun sendToAI() {
        if (winBinding == null) return
        val text = winBinding!!.etFloatingText.text.toString().trim()
        if (text.isEmpty() || text == "未识别到文字") {
            return
        }
        if (!ConfigManager.isConfigured()) {
            winBinding!!.svFloatingResult.visibility = View.VISIBLE
            winBinding!!.tvFloatingResult.text = "请先在App中配置API信息"
            return
        }

        val config = ConfigManager.getConfig()
        winBinding!!.pbFloating.visibility = View.VISIBLE
        winBinding!!.svFloatingResult.visibility = View.GONE
        winBinding!!.tvFloatingSend.isEnabled = false

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val api = RetrofitClient.getApi(config.baseUrl)
                val request = ChatCompletionRequest(
                    model = config.modelName,
                    messages = listOf(
                        Message("system", "你是一个专业的解题助手，擅长数学（包括高等数学、线性代数、概率统计）和各学科题目。请根据OCR识别的文字内容，还原题目、分析解题思路并给出详细解答。注意OCR可能将数学符号识别错误（如∫→f、∑→E、√→V、²→2、→→→等），请根据上下文还原正确的数学表达。"),
                        Message("user", "以下是通过OCR从图片中识别的文字（可能存在识别错误）：\n\n$text\n\n请还原题目并给出详细解答。")
                    ),
                    max_tokens = 4096
                )

                val response = api.chatCompletion(
                    authorization = "Bearer ${config.apiKey}",
                    request = request
                )
                withContext(Dispatchers.Main) {
                    winBinding?.let { binding ->
                        binding.pbFloating.visibility = View.GONE
                        binding.svFloatingResult.visibility = View.VISIBLE
                        if (response.isSuccessful && response.body() != null) {
                            val result = response.body()!!.choices.firstOrNull()?.message?.content ?: "无响应"
                            binding.tvFloatingResult.text = result
                        } else {
                            val errorBody = response.errorBody()?.string() ?: ""
                            binding.tvFloatingResult.text = "API错误: ${response.code()}"
                            Log.e(TAG, "API error: ${response.code()} - $errorBody")
                        }
                        binding.tvFloatingSend.isEnabled = true
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "API request failed", e)
                withContext(Dispatchers.Main) {
                    winBinding?.let { binding ->
                        binding.pbFloating.visibility = View.GONE
                        binding.svFloatingResult.visibility = View.VISIBLE
                        binding.tvFloatingResult.text = "请求失败: ${e.message}"
                        binding.tvFloatingSend.isEnabled = true
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        removeFloatingWindow()
        removeSelectorView()
        fullScreenBitmap?.recycle()
        fullScreenBitmap = null
        floatingBtnView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {}
        }
        floatingBtnView = null
        btnBinding = null
        releaseCaptureResources()
        projectionCallback?.let { mediaProjection?.unregisterCallback(it) }
        projectionCallback = null
        mediaProjection?.stop()
        mediaProjection = null
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }
}
