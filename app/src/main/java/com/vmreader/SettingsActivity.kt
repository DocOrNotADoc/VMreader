package com.vmreader

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.vmreader.databinding.ActivitySettingsBinding
import com.vmreader.utils.PrefsManager

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: PrefsManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        title = "Settings"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        
        prefs = PrefsManager(this)
        
        setupUI()
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }

    private fun setupUI() {
        val currentSize = prefs.fontSize
        binding.fontSizeSlider.value = currentSize
        binding.fontSizeValue.text = "${currentSize.toInt()} sp"

        binding.fontSizeSlider.addOnChangeListener { _, value, _ ->
            prefs.fontSize = value
            binding.fontSizeValue.text = "${value.toInt()} sp"
        }
    }
}
