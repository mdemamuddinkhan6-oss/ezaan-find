package com.example.device

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.R

class EzaanDeviceAdminReceiver : DeviceAdminReceiver()

object DeviceAdminHelper {
    const val GOOGLE_FIND_MY_DEVICE_URL = "https://www.google.com/android/find"

    fun componentName(context: Context): ComponentName =
        ComponentName(context.applicationContext, EzaanDeviceAdminReceiver::class.java)

    private fun dpm(context: Context): DevicePolicyManager? =
        context.applicationContext.getSystemService(DevicePolicyManager::class.java)

    fun isAdminActive(context: Context): Boolean =
        try {
            dpm(context)?.isAdminActive(componentName(context)) ?: false
        } catch (_: Exception) {
            false
        }

    fun createEnableAdminIntent(context: Context): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName(context))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                context.getString(R.string.device_admin_description)
            )
        }

    fun disableAdmin(context: Context): Boolean =
        try {
            val manager = dpm(context)
            val component = componentName(context)
            if (manager != null && manager.isAdminActive(component)) {
                manager.removeActiveAdmin(component)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }

    fun lockNow(context: Context): Result<Unit> {
        val manager = dpm(context)
            ?: return Result.failure(IllegalStateException("DevicePolicyManager उपलब्ध नहीं है"))
        if (!isAdminActive(context)) {
            return Result.failure(IllegalStateException("Device Admin permission nahi hai"))
        }
        return try {
            manager.lockNow()
            Result.success(Unit)
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("Device Admin permission nahi hai"))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Phone lock nahi ho saka"))
        }
    }

    /**
     * Self-service factory reset only. Requires visible user-granted Device Admin.
     * NEVER invoke from tests or admin remote commands.
     */
    fun wipeNow(context: Context): Result<Unit> {
        val manager = dpm(context)
            ?: return Result.failure(IllegalStateException("DevicePolicyManager उपलब्ध नहीं है"))
        if (!isAdminActive(context)) {
            return Result.failure(
                IllegalStateException("Device Admin permission nahi hai — Google Find My Device use karein")
            )
        }
        return try {
            manager.wipeData(0)
            Result.success(Unit)
        } catch (_: SecurityException) {
            Result.failure(
                IllegalStateException("Android policy ne wipe roka — Google Find My Device use karein")
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Factory reset fail: ${e.localizedMessage ?: "blocked"} — Google Find My Device use karein"
                )
            )
        }
    }
}
