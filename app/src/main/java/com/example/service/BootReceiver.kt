package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.device.DevicePrefs
import com.example.device.LocationReader
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

/**
 * Auto-resumes visible foreground live sharing after device reboot or app update
 * ONLY when the user is signed in, consent was previously given, sharing was ON,
 * and location permission is still granted.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val uid = Firebase.auth.currentUser?.uid ?: DevicePrefs.getActiveUid(context)
        val consent = DevicePrefs.isConsentGiven(context)
        val sharing = DevicePrefs.isSharingEnabled(context)
        val hasLoc = LocationReader.hasLocationPermission(context)

        if (!uid.isNullOrBlank() && consent && sharing && hasLoc) {
            try {
                EzaanTrackingService.start(context)
            } catch (e: Exception) {
                Log.w("BootReceiver", "Auto-resume blocked by Android policy: ${e.message}")
            }
        }
    }
}
