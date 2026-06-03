package com.example.ocraiapp

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.ocraiapp.databinding.ActivityConfigBinding
import com.example.ocraiapp.model.ApiConfig
import com.example.ocraiapp.utils.ConfigManager

class ConfigActivity : AppCompatActivity() {
    private lateinit var binding: ActivityConfigBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityConfigBinding.inflate(layoutInflater)
        setContentView(binding.root)

        loadConfig()

        binding.btnSave.setOnClickListener {
            saveConfig()
        }
    }

    private fun loadConfig() {
        val config = ConfigManager.getConfig()
        binding.etBaseUrl.setText(config.baseUrl)
        binding.etApiKey.setText(config.apiKey)
        binding.etModelName.setText(config.modelName)
    }

    private fun saveConfig() {
        val baseUrl = binding.etBaseUrl.text.toString().trim()
        val apiKey = binding.etApiKey.text.toString().trim()
        val modelName = binding.etModelName.text.toString().trim()

        if (baseUrl.isEmpty() || apiKey.isEmpty() || modelName.isEmpty()) {
            Toast.makeText(this, R.string.config_required, Toast.LENGTH_SHORT).show()
            return
        }

        val config = ApiConfig(
            baseUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/",
            apiKey = apiKey,
            modelName = modelName
        )

        ConfigManager.saveConfig(config)
        Toast.makeText(this, R.string.config_saved, Toast.LENGTH_SHORT).show()
        finish()
    }
}
