
package com.example.whatsappvoiceassistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

class CallStateManager(
    context: Context,
    private val onCallStateChanged: (Boolean) -> Unit
) {

    private val appContext = context.applicationContext

    private val telephonyManager =
        appContext.getSystemService(Context.TELEPHONY_SERVICE)
                as TelephonyManager

    private val phoneStateListener = object : PhoneStateListener() {

        override fun onCallStateChanged(
            state: Int,
            phoneNumber: String?
        ) {
            super.onCallStateChanged(state, phoneNumber)

            val isCallActive =
                state != TelephonyManager.CALL_STATE_IDLE

            onCallStateChanged(isCallActive)
        }
    }

    fun startMonitoring() {

        val permissionGranted =
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED

        if (!permissionGranted) return

        telephonyManager.listen(
            phoneStateListener,
            PhoneStateListener.LISTEN_CALL_STATE
        )
    }

    fun stopMonitoring() {
        telephonyManager.listen(
            phoneStateListener,
            PhoneStateListener.LISTEN_NONE
        )
    }
}
