package com.example.ocraiapp.utils

import android.content.Context
import android.content.SharedPreferences
import com.example.ocraiapp.model.ApiConfig

object ConfigManager {
    private const val PREFS_NAME = "api_config"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_MODEL_NAME = "model_name"
    
    private lateinit var prefs: SharedPreferences
    
    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    
    fun saveConfig(config: ApiConfig) {
        prefs.edit().apply {
            putString(KEY_BASE_URL, config.baseUrl)
            putString(KEY_API_KEY, config.apiKey)
            putString(KEY_MODEL_NAME, config.modelName)
            apply()
        }
    }
    
    fun getConfig(): ApiConfig {
        return ApiConfig(
            baseUrl = prefs.getString(KEY_BASE_URL, "") ?: "",
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            modelName = prefs.getString(KEY_MODEL_NAME, "") ?: ""
        )
    }
    
    fun isConfigured(): Boolean {
        val config = getConfig()
        return config.baseUrl.isNotEmpty() && config.apiKey.isNotEmpty() && config.modelName.isNotEmpty()
    }
}
