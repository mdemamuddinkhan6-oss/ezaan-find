package com.example.device

import android.content.Context
import java.util.UUID

/**
 * Local persistent storage for stable installation deviceId, consent/sharing auto-resume,
 * and per-command user consent flags. Never stores any password or credential.
 */
object DevicePrefs {
    private const val PREFS_NAME = "ezaan_find_prefs"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_CONSENT = "consent_given"
    private const val KEY_SHARING = "sharing_enabled"
    private const val KEY_ALERT_CONSENT = "alert_consent"
    private const val KEY_RING_CONSENT = "ring_consent"
    private const val KEY_ACTIVE_UID = "active_uid"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getDeviceId(context: Context): String {
        val p = prefs(context)
        val existing = p.getString(KEY_DEVICE_ID, null)?.trim()
        if (!existing.isNullOrBlank() && existing.length >= 8) return existing
        val generated = UUID.randomUUID().toString()
        p.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun isConsentGiven(context: Context): Boolean = prefs(context).getBoolean(KEY_CONSENT, false)
    fun setConsentGiven(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_CONSENT, value).apply()
    }

    fun isSharingEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SHARING, false)
    fun setSharingEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHARING, value).apply()
    }

    fun isAlertConsent(context: Context): Boolean = prefs(context).getBoolean(KEY_ALERT_CONSENT, true)
    fun setAlertConsent(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALERT_CONSENT, value).apply()
    }

    fun isRingConsent(context: Context): Boolean = prefs(context).getBoolean(KEY_RING_CONSENT, true)
    fun setRingConsent(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_RING_CONSENT, value).apply()
    }

    fun getActiveUid(context: Context): String? = prefs(context).getString(KEY_ACTIVE_UID, null)
    fun setActiveUid(context: Context, uid: String?) {
        prefs(context).edit().putString(KEY_ACTIVE_UID, uid).apply()
    }

    fun clearSessionKeepingDeviceId(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_SHARING, false)
            .remove(KEY_ACTIVE_UID)
            .apply()
    }
}
