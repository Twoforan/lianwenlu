package com.lianwenqi.app.update

import android.content.Context
import android.content.SharedPreferences

/** Tracks observed app versions independently from user settings. */
internal class UpdateAnnouncementStore(context: Context) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /** Advances the observed version atomically so repeated launches cannot announce it again. */
    fun shouldShowForLaunch(
        currentVersionCode: Long,
        firstInstallTime: Long,
        lastUpdateTime: Long
    ): Boolean = synchronized(PROCESS_LOCK) {
        val previous = preferences.getLong(KEY_LAST_VERSION_CODE, 0L).takeIf { it > 0L }
        val shouldShow = UpdateAnnouncementPolicy.shouldShow(
            currentVersionCode = currentVersionCode,
            previousVersionCode = previous,
            firstInstallTime = firstInstallTime,
            lastUpdateTime = lastUpdateTime
        )
        if (currentVersionCode > 0L) {
            preferences.edit().putLong(KEY_LAST_VERSION_CODE, currentVersionCode).commit()
        }
        shouldShow
    }

    fun acknowledge(versionCode: Long) {
        if (versionCode <= 0L) return
        preferences.edit().putLong(KEY_ACKNOWLEDGED_VERSION_CODE, versionCode).apply()
    }

    fun isAcknowledged(versionCode: Long): Boolean =
        versionCode > 0L && preferences.getLong(KEY_ACKNOWLEDGED_VERSION_CODE, 0L) >= versionCode

    private companion object {
        const val PREFERENCES_NAME = "update_announcement"
        const val KEY_LAST_VERSION_CODE = "last_version_code"
        const val KEY_ACKNOWLEDGED_VERSION_CODE = "acknowledged_version_code"
        val PROCESS_LOCK = Any()
    }
}
