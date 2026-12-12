/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.thermal

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.StringRes
import androidx.preference.PreferenceManager
import com.xiaomi.settings.R
import java.io.File

/**
 * Per-app thermal profiles for mi_thermald.
 *
 * mi_thermald watches /sys/class/thermal/thermal_message/sconfig and loads the
 * matching /odm/etc/thermal-*.conf profile. The values below were mapped on
 * myron (OS4.0.2) by writing each value and reading the profile mi_thermald
 * decrypted into /data/vendor/thermal/decrypt.txt. Unknown values fall back to
 * the normal profile.
 */
object ThermalUtils {

    private const val TAG = "ThermalUtils"
    private val DEBUG = Log.isLoggable(TAG, Log.DEBUG)

    private const val SCONFIG = "/sys/devices/virtual/thermal/thermal_message/sconfig"

    const val KEY_ENABLED = "thermal_per_app_enabled"
    const val KEY_DEFAULT = "thermal_default_profile"
    const val KEY_APP_PREFIX = "thermal_app_"

    /** Per-app value meaning "pick a profile from the app category". */
    const val VALUE_AUTO = "auto"

    enum class Profile(val sconfig: Int, @StringRes val label: Int) {
        NORMAL(0, R.string.thermal_profile_normal),
        GAME(19, R.string.thermal_profile_game),
        GAME_HEAVY(18, R.string.thermal_profile_game_heavy),
        PERFORMANCE(6, R.string.thermal_profile_performance),
        CAMERA(15, R.string.thermal_profile_camera),
        VIDEO(11, R.string.thermal_profile_video),
        VIDEOCHAT(14, R.string.thermal_profile_videochat),
        NAVIGATION(10, R.string.thermal_profile_navigation),
        PHONE(5, R.string.thermal_profile_phone);

        val value: String
            get() = sconfig.toString()

        companion object {
            fun fromValue(value: String?): Profile? = entries.firstOrNull { it.value == value }
        }
    }

    val DEFAULT_PROFILE = Profile.NORMAL

    private var lastWritten: Int? = null

    fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context)

    fun isPerAppEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun getDefaultProfile(context: Context): Profile =
        Profile.fromValue(prefs(context).getString(KEY_DEFAULT, null)) ?: DEFAULT_PROFILE

    /** The stored choice for [packageName]: a [Profile] value or [VALUE_AUTO]. */
    fun getAppValue(context: Context, packageName: String): String =
        prefs(context).getString(KEY_APP_PREFIX + packageName, VALUE_AUTO) ?: VALUE_AUTO

    /** Profile picked by [VALUE_AUTO], or null when the default profile applies. */
    fun getAutoProfile(appInfo: ApplicationInfo?): Profile? {
        if (appInfo == null) return null
        @Suppress("DEPRECATION")
        if (appInfo.flags and ApplicationInfo.FLAG_IS_GAME != 0) return Profile.GAME
        return when (appInfo.category) {
            ApplicationInfo.CATEGORY_GAME -> Profile.GAME
            ApplicationInfo.CATEGORY_VIDEO -> Profile.VIDEO
            ApplicationInfo.CATEGORY_MAPS -> Profile.NAVIGATION
            else -> null
        }
    }

    fun resolveProfile(context: Context, packageName: String?): Profile {
        val default = getDefaultProfile(context)
        if (packageName == null || !isPerAppEnabled(context)) return default
        Profile.fromValue(getAppValue(context, packageName))?.let {
            return it
        }
        val appInfo =
            try {
                context.packageManager.getApplicationInfo(packageName, 0)
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
        return getAutoProfile(appInfo) ?: default
    }

    @Synchronized
    fun apply(profile: Profile, force: Boolean = false) {
        if (!force && lastWritten == profile.sconfig) return
        try {
            File(SCONFIG).writeText(profile.value)
            lastWritten = profile.sconfig
            if (DEBUG) Log.d(TAG, "sconfig <- ${profile.sconfig} ($profile)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write $SCONFIG", e)
        }
    }
}
