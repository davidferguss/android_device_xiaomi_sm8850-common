/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.xiaomi.settings.thermal

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import com.android.settingslib.widget.MainSwitchPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.xiaomi.settings.R

class ThermalSettingsFragment : SettingsBasePreferenceFragment() {

    private data class AppEntry(
        val packageName: String,
        val label: String,
        val icon: Drawable,
        val info: ApplicationInfo,
    )

    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var destroyed = false

    private val appsCategory by lazy { findPreference<PreferenceCategory>(KEY_APPS)!! }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_thermal, rootKey)

        val switchBar = findPreference<MainSwitchPreference>(ThermalUtils.KEY_ENABLED)!!
        switchBar.isChecked = ThermalUtils.isPerAppEnabled(requireContext())
        switchBar.setOnPreferenceChangeListener { _, newValue ->
            appsCategory.isEnabled = newValue as Boolean
            true
        }

        findPreference<ListPreference>(ThermalUtils.KEY_DEFAULT)!!.apply {
            entries = profileLabels()
            entryValues = ThermalUtils.Profile.entries.map { it.value }.toTypedArray()
            if (value == null) value = ThermalUtils.DEFAULT_PROFILE.value
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        }

        appsCategory.isEnabled = switchBar.isChecked
        loadApps()
    }

    override fun onDestroy() {
        destroyed = true
        super.onDestroy()
    }

    private fun profileLabels(): Array<String> =
        ThermalUtils.Profile.entries.map { getString(it.label) }.toTypedArray()

    private fun loadApps() {
        val context = requireContext().applicationContext
        Thread {
                val pm = context.packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val apps =
                    pm.queryIntentActivities(launcher, 0)
                        .map { it.activityInfo.applicationInfo }
                        .distinctBy { it.packageName }
                        .filter { it.packageName != context.packageName }
                        .map {
                            AppEntry(
                                it.packageName,
                                it.loadLabel(pm).toString(),
                                it.loadIcon(pm),
                                it,
                            )
                        }
                        .sortedBy { it.label.lowercase() }
                handler.post { if (!destroyed && isAdded) showApps(apps) }
            }
            .start()
    }

    private fun showApps(apps: List<AppEntry>) {
        val context = preferenceManager.context
        val labels = profileLabels()
        val values = ThermalUtils.Profile.entries.map { it.value }
        appsCategory.removeAll()
        apps.forEach { app ->
            val autoProfile = ThermalUtils.getAutoProfile(app.info)
            val autoLabel =
                getString(
                    R.string.thermal_profile_auto,
                    getString(autoProfile?.label ?: R.string.thermal_profile_default),
                )
            val pref =
                ListPreference(context).apply {
                    key = ThermalUtils.KEY_APP_PREFIX + app.packageName
                    title = app.label
                    icon = app.icon
                    dialogTitle = app.label
                    entries = arrayOf(autoLabel, *labels)
                    entryValues = arrayOf(ThermalUtils.VALUE_AUTO, *values.toTypedArray())
                    setDefaultValue(ThermalUtils.VALUE_AUTO)
                    isIconSpaceReserved = true
                    summaryProvider =
                        Preference.SummaryProvider<ListPreference> { it.entry ?: autoLabel }
                }
            appsCategory.addPreference(pref)
        }
    }

    companion object {
        private const val KEY_APPS = "thermal_apps"
    }
}
