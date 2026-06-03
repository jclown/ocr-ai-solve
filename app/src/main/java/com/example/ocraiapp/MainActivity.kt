package com.example.ocraiapp

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.ocraiapp.databinding.ActivityMainBinding
import com.example.ocraiapp.model.ChatCompletionRequest
import com.example.ocraiapp.model.Message
import com.example.ocraiapp.service.FloatingService
import com.example.ocraiapp.utils.ConfigManager
import com.example.ocraiapp.utils.RequestLogger
import com.example.ocraiapp.utils.RetrofitClient
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var isProcessing = false
    private var isFloatingEnabled = false

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val photoPath = result.data?.getStringExtra("photo_path")
            if (photoPath != null) {
                val bitmap = BitmapFactory.decodeFile(photoPath)
                if (bitmap != null) {
                    binding.ivCapturedImage.visibility = View.VISIBLE
                    binding.ivCapturedImage.setImageBitmap(bitmap)
                    val scaledBitmap = scaleBitmapForOCR(bitmap)
                    extractTextFromBitmap(scaledBitmap)
                } else {
                    Toast.makeText(this, "图片加载失败", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            openCamera()
        } else {
            Toast.makeText(this, R.string.camera_permission_required, Toast.LENGTH_SHORT).show()
        }
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(this)) {
            startFloatingService()
        } else {
            Toast.makeText(this, "需要悬浮窗权限才能使用后台截屏功能", Toast.LENGTH_SHORT).show()
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            saveProjectionToken(result.resultCode, result.data!!)
            val serviceIntent = Intent(this, FloatingService::class.java).apply {
                putExtra("resultCode", result.resultCode)
                putExtra("resultData", result.data)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
            isFloatingEnabled = true
            updateFloatingButton()
            moveTaskToBack(true)
        } else {
            Toast.makeText(this, "需要截屏权限", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("OCRAIApp", "Uncaught exception on $thread", throwable)
        }

        try {
            ConfigManager.init(this)
        } catch (e: Exception) {
            Log.e("MainActivity", "ConfigManager init failed", e)
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnConfig.setOnClickListener {
            startActivity(Intent(this, ConfigActivity::class.java))
        }

        binding.btnTakePhoto.setOnClickListener {
            if (isProcessing) {
                Toast.makeText(this, "正在处理中，请稍候", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                openCamera()
            } else {
                requestPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        binding.btnSendToAI.setOnClickListener {
            sendToAI()
        }

        binding.btnViewLog.setOnClickListener {
            showLogDialog()
        }

        binding.btnToggleFloating.setOnClickListener {
            if (isFloatingServiceRunning()) {
                stopFloatingService()
            } else {
                startFloatingService()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (isFloatingEnabled && !isFloatingServiceRunning()) {
            isFloatingEnabled = false
        }
        updateFloatingButton()
    }

    override fun onBackPressed() {
        finish()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!isFloatingServiceRunning() && Settings.canDrawOverlays(this)) {
            startFloatingServiceWithCachedToken()
        }
    }

    private fun isFloatingServiceRunning(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Integer.MAX_VALUE)
            .any { it.service.className == FloatingService::class.java.name }
    }

    private fun startFloatingService() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            overlayPermissionLauncher.launch(intent)
            return
        }

        val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val intent = projectionManager.createScreenCaptureIntent()
        mediaProjectionLauncher.launch(intent)
    }

    private fun startFloatingServiceWithCachedToken() {
        if (isFloatingServiceRunning()) return

        val cached = loadProjectionToken()
        if (cached != null) {
            val serviceIntent = Intent(this, FloatingService::class.java).apply {
                putExtra("resultCode", cached.first)
                putExtra("resultData", cached.second)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
            isFloatingEnabled = true
            updateFloatingButton()
        }
    }

    private fun stopFloatingService() {
        val serviceIntent = Intent(this, FloatingService::class.java).apply {
            action = "STOP"
        }
        startService(serviceIntent)
        isFloatingEnabled = false
        binding.btnToggleFloating.text = "开启悬浮按钮"
    }

    private fun updateFloatingButton() {
        if (isFloatingServiceRunning()) {
            binding.btnToggleFloating.text = "关闭悬浮按钮"
        } else {
            binding.btnToggleFloating.text = "开启悬浮按钮"
        }
    }

    private fun saveProjectionToken(resultCode: Int, data: Intent) {
        val prefs = getSharedPreferences("projection_token", MODE_PRIVATE)
        prefs.edit().putInt("resultCode", resultCode).apply()
        val uri = data.toUri(Intent.URI_INTENT_SCHEME)
        prefs.edit().putString("resultData", uri).apply()
    }

    private fun loadProjectionToken(): Pair<Int, Intent>? {
        val prefs = getSharedPreferences("projection_token", MODE_PRIVATE)
        val code = prefs.getInt("resultCode", 0)
        val uriStr = prefs.getString("resultData", null) ?: return null
        return try {
            val intent = Intent.parseUri(uriStr, Intent.URI_INTENT_SCHEME)
            Pair(code, intent)
        } catch (e: Exception) {
            Log.e("MainActivity", "Failed to parse cached projection token", e)
            null
        }
    }

    private fun openCamera() {
        val intent = Intent(this, CameraActivity::class.java)
        cameraLauncher.launch(intent)
    }

    private fun scaleBitmapForOCR(bitmap: Bitmap): Bitmap {
        val maxDimension = 1280
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDimension && height <= maxDimension) {
            return bitmap
        }
        val ratio = Math.min(maxDimension.toDouble() / width, maxDimension.toDouble() / height)
        val newWidth = (width * ratio).toInt()
        val newHeight = (height * ratio).toInt()
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
    }

    private fun extractTextFromBitmap(bitmap: Bitmap) {
        isProcessing = true
        showProgress(true)
        val image = InputImage.fromBitmap(bitmap, 0)
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val text = visionText.text
                if (text.isEmpty()) {
                    binding.tvExtractedText.setText("")
                } else {
                    binding.tvExtractedText.setText(text)
                }
                showProgress(false)
                isProcessing = false
            }
            .addOnFailureListener { e ->
                Log.e("MainActivity", "Text recognition failed", e)
                binding.tvExtractedText.setText("文字提取失败: ${e.message}")
                showProgress(false)
                isProcessing = false
            }
    }

    private fun sendToAI() {
        val extractedText = binding.tvExtractedText.text.toString().trim()
        if (extractedText.isEmpty()) {
            Toast.makeText(this, "请先拍照并提取文字", Toast.LENGTH_SHORT).show()
            return
        }

        if (!ConfigManager.isConfigured()) {
            Toast.makeText(this, "请先配置API信息", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, ConfigActivity::class.java))
            return
        }

        val config = ConfigManager.getConfig()
        showProgress(true)
        binding.tvResult.text = ""
        binding.btnViewLog.visibility = View.GONE

        RequestLogger.clear()
        RequestLogger.append("配置信息:")
        RequestLogger.append("  BaseURL: ${config.baseUrl}")
        RequestLogger.append("  Model: ${config.modelName}")
        RequestLogger.append("  API Key: ${config.apiKey.take(8)}...")
        RequestLogger.append("")

        lifecycleScope.launch {
            try {
                val api = RetrofitClient.getApi(config.baseUrl)
                val request = ChatCompletionRequest(
                    model = config.modelName,
                    messages = listOf(
                        Message("system", "你是一个解题助手，分析题目和类型给出正确答案"),
                        Message("user", "问题：\n\n$extractedText")
                    )
                )

                RequestLogger.append("请求参数:")
                RequestLogger.append("  Endpoint: POST v1/chat/completions")
                RequestLogger.append("  Model: ${request.model}")
                RequestLogger.append("  Messages: ${request.messages.size}条")

                val response = api.chatCompletion(
                    authorization = "Bearer ${config.apiKey}",
                    request = request
                )

                RequestLogger.append("")
                RequestLogger.append("响应概要:")
                RequestLogger.append("  Code: ${response.code()}")
                RequestLogger.append("  Message: ${response.message()}")
                RequestLogger.append("  Successful: ${response.isSuccessful}")

                if (response.isSuccessful && response.body() != null) {
                    val result = response.body()!!.choices.firstOrNull()?.message?.content ?: "无响应"
                    binding.tvResult.text = result
                } else {
                    val errorBody = response.errorBody()?.string() ?: ""
                    RequestLogger.append("  Error Body: $errorBody")
                    binding.tvResult.text = "API错误: ${response.code()} - $errorBody"
                }
            } catch (e: Exception) {
                RequestLogger.append("")
                RequestLogger.append("请求异常:")
                RequestLogger.append("  Type: ${e.javaClass.simpleName}")
                RequestLogger.append("  Message: ${e.message}")
                e.cause?.let {
                    RequestLogger.append("  Cause: ${it.javaClass.simpleName}: ${it.message}")
                }
                binding.tvResult.text = "请求失败: ${e.javaClass.simpleName}: ${e.message}"
            } finally {
                RequestLogger.finalizeLog()
                binding.btnViewLog.visibility = View.VISIBLE
                showProgress(false)
            }
        }
    }

    private fun showLogDialog() {
        val logContent = RequestLogger.getLog()
        if (logContent.isEmpty()) {
            Toast.makeText(this, "暂无请求日志", Toast.LENGTH_SHORT).show()
            return
        }

        val scrollView = ScrollView(this).apply {
            setPadding(24, 16, 24, 16)
        }

        val textView = TextView(this).apply {
            text = logContent
            textSize = 12f
            setTextColor(resources.getColor(android.R.color.black, null))
            setTextIsSelectable(true)
        }
        scrollView.addView(textView)

        AlertDialog.Builder(this)
            .setTitle("请求详细日志")
            .setView(scrollView)
            .setPositiveButton("关闭", null)
            .setNeutralButton("复制") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("Request Log", logContent)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "日志已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showProgress(show: Boolean) {
        binding.progressBar.visibility = if (show) View.VISIBLE else View.GONE
    }
}
