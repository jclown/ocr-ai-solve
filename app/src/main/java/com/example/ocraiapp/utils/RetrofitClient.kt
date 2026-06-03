package com.example.ocraiapp.utils

import android.util.Log
import com.example.ocraiapp.network.OpenAIApi
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {
    private const val TAG = "RetrofitClient"
    private var retrofit: Retrofit? = null

    fun getApi(baseUrl: String): OpenAIApi {
        var fixedUrl = baseUrl.trim()
        if (!fixedUrl.startsWith("http://") && !fixedUrl.startsWith("https://")) {
            fixedUrl = "https://$fixedUrl"
        }
        if (!fixedUrl.endsWith("/")) {
            fixedUrl = "$fixedUrl/"
        }

        Log.d(TAG, "Creating API with baseUrl: $fixedUrl")

        if (retrofit == null || retrofit?.baseUrl()?.toString() != fixedUrl) {
            val loggingInterceptor = HttpLoggingInterceptor { message ->
                Log.d("HTTP_LOG", message)
            }.apply {
                level = HttpLoggingInterceptor.Level.BODY
            }

            val client = OkHttpClient.Builder()
                .connectTimeout(60, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .addInterceptor(RequestLogger.createInterceptor())
                .addInterceptor(loggingInterceptor)
                .build()

            retrofit = Retrofit.Builder()
                .baseUrl(fixedUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
        }
        return retrofit!!.create(OpenAIApi::class.java)
    }
}
