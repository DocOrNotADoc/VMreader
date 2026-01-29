package com.vmreader.utils

import android.content.Context
import android.content.SharedPreferences

class PrefsManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("vm_reader_prefs", Context.MODE_PRIVATE)

    var fontSize: Float
        get() = prefs.getFloat("font_size", 16f)
        set(value) = prefs.edit().putFloat("font_size", value).apply()
        
    // Add other prefs here
}
