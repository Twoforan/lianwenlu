package com.lianwenqi.app.update

/** Pure policy for distinguishing an app upgrade from its first install. */
internal object UpdateAnnouncementPolicy {
    fun shouldShow(
        currentVersionCode: Long,
        previousVersionCode: Long?,
        firstInstallTime: Long,
        lastUpdateTime: Long
    ): Boolean {
        if (currentVersionCode <= 0L) return false
        return if (previousVersionCode != null && previousVersionCode > 0L) {
            currentVersionCode > previousVersionCode
        } else {
            // The new tracking key is absent on users upgrading from an older app.
            // PackageManager preserves firstInstallTime and advances lastUpdateTime on replacement.
            firstInstallTime > 0L && lastUpdateTime > firstInstallTime
        }
    }
}
