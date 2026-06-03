package com.example.ocraiapp.utils

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RequestLogger {
    private val logBuffer = StringBuilder()
    private var currentLog: String = ""

    fun clear() {
        logBuffer.clear()
        currentLog = ""
    }

    fun append(text: String) {
        logBuffer.appendLine(text)
    }

    fun getLog(): String {
        return currentLog
    }

    fun finalizeLog() {
        currentLog = logBuffer.toString()
    }

    fun createInterceptor(): Interceptor {
        return Interceptor { chain ->
            val request = chain.request()
            val timestamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date())

            logBuffer.appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            logBuffer.appendLine("⏰ 时间: $timestamp")
            logBuffer.appendLine()
            logBuffer.appendLine("📤 请求:")
            logBuffer.appendLine("  ${request.method} ${request.url}")
            logBuffer.appendLine("  Headers:")
            request.headers.forEach { (name, value) ->
                val displayValue = if (name.equals("Authorization", ignoreCase = true)) {
                    if (value.length > 15) value.take(15) + "..." else value
                } else {
                    value
                }
                logBuffer.appendLine("    $name: $displayValue")
            }

            request.body?.let { body ->
                val buffer = Buffer()
                body.writeTo(buffer)
                val bodyStr = buffer.readUtf8()
                logBuffer.appendLine("  Body:")
                logBuffer.appendLine("    $bodyStr")
            }

            logBuffer.appendLine()

            val startTime = System.currentTimeMillis()
            val response: Response
            try {
                response = chain.proceed(request)
            } catch (e: Exception) {
                logBuffer.appendLine("❌ 请求异常:")
                logBuffer.appendLine("  ${e.javaClass.simpleName}: ${e.message}")
                logBuffer.appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                finalizeLog()
                throw e
            }

            val elapsed = System.currentTimeMillis() - startTime

            logBuffer.appendLine("📥 响应:")
            logBuffer.appendLine("  Code: ${response.code} ${response.message}")
            logBuffer.appendLine("  耗时: ${elapsed}ms")
            logBuffer.appendLine("  Headers:")
            response.headers.forEach { (name, value) ->
                logBuffer.appendLine("    $name: $value")
            }

            val responseBody = response.body
            val contentType = responseBody?.contentType()
            val bodyString = responseBody?.string() ?: ""

            if (bodyString.length > 2000) {
                logBuffer.appendLine("  Body (截断, 总长${bodyString.length}):")
                logBuffer.appendLine("    ${bodyString.take(2000)}...")
            } else {
                logBuffer.appendLine("  Body:")
                logBuffer.appendLine("    $bodyString")
            }

            logBuffer.appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            finalizeLog()

            response.newBuilder()
                .body(bodyString.toResponseBody(contentType))
                .build()
        }
    }
}
