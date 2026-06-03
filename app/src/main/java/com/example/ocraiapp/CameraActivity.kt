package com.example.ocraiapp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.example.ocraiapp.databinding.ActivityCameraBinding
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraActivity : AppCompatActivity() {
    private lateinit var binding: ActivityCameraBinding
    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
    private var isFrontCamera = false
    private var cameraProvider: ProcessCameraProvider? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCameraBinding.inflate(layoutInflater)
        setContentView(binding.root)

        cameraExecutor = Executors.newSingleThreadExecutor()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera(CameraSelector.DEFAULT_BACK_CAMERA)
        } else {
            Toast.makeText(this, "需要相机权限", Toast.LENGTH_SHORT).show()
            finishActivity()
        }

        binding.btnCapture.setOnClickListener {
            takePhoto()
        }

        binding.btnCancel.setOnClickListener {
            finishActivity()
        }

        binding.btnSwitchCamera.setOnClickListener {
            isFrontCamera = !isFrontCamera
            val selector = if (isFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            startCamera(selector)
        }
    }

    private fun finishActivity() {
        try {
            cameraProvider?.unbindAll()
        } catch (e: Exception) {
            Log.e("CameraActivity", "unbindAll failed", e)
        }
        setResult(RESULT_CANCELED)
        finish()
    }

    private fun startCamera(cameraSelector: CameraSelector) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            try {
                cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(binding.previewView.surfaceProvider)

                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(ImageCapture.FLASH_MODE_AUTO)
                    .build()

                cameraProvider?.unbindAll()
                cameraProvider?.bindToLifecycle(
                    this,
                    cameraSelector,
                    preview,
                    imageCapture
                )
                Log.d("CameraActivity", "Camera bound successfully, imageCapture=$imageCapture")
            } catch (e: Exception) {
                Log.e("CameraActivity", "Camera binding failed", e)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val capture = imageCapture
        if (capture == null) {
            Log.e("CameraActivity", "imageCapture is null, cannot take photo")
            Toast.makeText(this, "相机未就绪，请重试", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnCapture.isEnabled = false
        binding.btnCapture.alpha = 0.5f

        val photoFile = File(cacheDir, "photo_${System.currentTimeMillis()}.jpg")
        val outputFileOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        Log.d("CameraActivity", "Taking photo, saving to: ${photoFile.absolutePath}")

        capture.takePicture(
            outputFileOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    Log.d("CameraActivity", "Photo saved successfully: ${photoFile.absolutePath}, exists=${photoFile.exists()}, size=${photoFile.length()}")
                    if (photoFile.exists() && photoFile.length() > 0) {
                        val intent = Intent().apply {
                            putExtra("photo_path", photoFile.absolutePath)
                        }
                        try {
                            cameraProvider?.unbindAll()
                        } catch (e: Exception) {
                            Log.e("CameraActivity", "unbindAll after save failed", e)
                        }
                        setResult(RESULT_OK, intent)
                        finish()
                    } else {
                        Toast.makeText(this@CameraActivity, "拍照失败：文件为空", Toast.LENGTH_SHORT).show()
                        binding.btnCapture.isEnabled = true
                        binding.btnCapture.alpha = 1.0f
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e("CameraActivity", "Photo capture failed: ${exception.imageCaptureError}, msg=${exception.message}", exception)
                    Toast.makeText(this@CameraActivity, "拍照失败: ${exception.message}", Toast.LENGTH_SHORT).show()
                    binding.btnCapture.isEnabled = true
                    binding.btnCapture.alpha = 1.0f
                }
            }
        )
    }

    override fun onBackPressed() {
        finishActivity()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            cameraProvider?.unbindAll()
        } catch (e: Exception) {
            Log.e("CameraActivity", "onDestroy unbindAll failed", e)
        }
        cameraExecutor.shutdown()
    }
}
