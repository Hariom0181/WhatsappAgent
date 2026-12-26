package com.example.whatsappvoiceassistant

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Master on/off switch for the whole app.
 * ON  = listener, voice service, speech and replies all work.
 * OFF = messages are ignored, the voice service is stopped, nothing is spoken.
 */
object AssistantSettings {

    private const val PREFS = "assistant_settings"
    private const val KEY_ENABLED = "assistant_enabled"

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var loaded = false

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        _enabled.value = prefs(context).getBoolean(KEY_ENABLED, true)
        loaded = true
    }

    fun isEnabled(context: Context): Boolean {
        load(context)
        return _enabled.value
    }

    fun setEnabled(context: Context, value: Boolean) {
        load(context)
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
    }
}
