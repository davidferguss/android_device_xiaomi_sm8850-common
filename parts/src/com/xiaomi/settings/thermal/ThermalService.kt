/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.thermal

import android.app.ActivityTaskManager
import android.app.Service
import android.app.TaskStackListener
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.UserHandle
import android.util.Log

class ThermalService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var foregroundPackage: String? = null
    private var screenOn = true

    private val taskListener =
        object : TaskStackListener() {
            override fun onTaskStackChanged() {
                handler.post { updateForegroundApp() }
            }
        }

    private val screenStateReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                screenOn = intent.action != Intent.ACTION_SCREEN_OFF
                if (DEBUG) Log.d(TAG, "screenOn=$screenOn")
                if (screenOn) updateForegroundApp() else applyProfile()
            }
        }

    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != null && key.startsWith("thermal_")) applyProfile()
        }

    override fun onCreate() {
        super.onCreate()
        if (DEBUG) Log.d(TAG, "onCreate")
        try {
            ActivityTaskManager.getService().registerTaskStackListener(taskListener)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register task stack listener", e)
        }
        registerReceiver(
            screenStateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
        )
        ThermalUtils.prefs(this).registerOnSharedPreferenceChangeListener(prefsListener)
        updateForegroundApp(force = true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        if (DEBUG) Log.d(TAG, "onDestroy")
        try {
            ActivityTaskManager.getService().unregisterTaskStackListener(taskListener)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister task stack listener", e)
        }
        unregisterReceiver(screenStateReceiver)
        ThermalUtils.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateForegroundApp(force: Boolean = false) {
        val pkg =
            try {
                ActivityTaskManager.getService().focusedRootTaskInfo?.topActivity?.packageName
            } catch (e: Exception) {
                Log.e(TAG, "Failed to get focused task", e)
                null
            }
        if (pkg != null) foregroundPackage = pkg
        applyProfile(force)
    }

    private fun applyProfile(force: Boolean = false) {
        // Screen off: never keep a game/performance profile running in the pocket.
        val profile =
            if (screenOn) ThermalUtils.resolveProfile(this, foregroundPackage)
            else ThermalUtils.getDefaultProfile(this)
        if (DEBUG) Log.d(TAG, "foreground=$foregroundPackage -> $profile")
        ThermalUtils.apply(profile, force)
    }

    companion object {
        private const val TAG = "ThermalService"
        private val DEBUG = Log.isLoggable(TAG, Log.DEBUG)

        fun startService(context: Context) {
            context.startServiceAsUser(
                Intent(context, ThermalService::class.java),
                UserHandle.CURRENT,
            )
        }
    }
}
