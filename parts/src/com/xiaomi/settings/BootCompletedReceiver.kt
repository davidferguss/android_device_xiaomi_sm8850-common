/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserHandle
import android.util.Log
import com.xiaomi.settings.battery.BypassChargingUtils
import com.xiaomi.settings.haptics.HapticsService
import com.xiaomi.settings.haptics.HapticsSettingsActivity
import com.xiaomi.settings.haptics.VibratorTunerWrapper
import com.xiaomi.settings.thermal.ThermalService
import com.xiaomi.settings.touch.TouchReportRateService

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (DEBUG) Log.d(TAG, "Received boot completed intent: ${intent.action}")
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> onBootCompleted(context)
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> onLockedBootCompleted(context)
        }
    }

    private fun onBootCompleted(context: Context) {
        val hapticsSupported = VibratorTunerWrapper.isSupported(context)
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context, HapticsSettingsActivity::class.java),
                if (hapticsSupported) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }.onFailure { e -> Log.w(TAG, "Failed to update HapticsSettingsActivity state", e) }
        if (hapticsSupported) {
            context.startServiceAsUser(Intent(context, HapticsService::class.java), UserHandle.CURRENT)
        }
    }

    private fun onLockedBootCompleted(context: Context) {
        // Touch
        TouchReportRateService.startService(context)

        // Thermal profiles
        ThermalService.startService(context)

        // Clear any stale bypass charging vote on boot
        BypassChargingUtils.disableIfActive("boot")
    }

    companion object {
        private const val TAG = "BootReceiver"
        private val DEBUG = Log.isLoggable(TAG, Log.DEBUG)
    }
}
