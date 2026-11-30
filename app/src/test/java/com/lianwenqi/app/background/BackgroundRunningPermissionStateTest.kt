package com.lianwenqi.app.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundRunningPermissionStateTest {
    @Test
    fun canRunRequiresEveryPermissionForAllSixteenCombinations() {
        for (mask in 0..15) {
            val state = BackgroundRunningPermissionState(
                batteryExempt = mask and 1 != 0,
                notificationPermissionGranted = mask and 2 != 0,
                notificationsEnabled = mask and 4 != 0,
                channelEnabled = mask and 8 != 0
            )
            assertEquals("Unexpected permission gate for mask=$mask", mask == 15, state.canRun)
            if (state.canRun) {
                assertNull(state.missingPermissionMessage)
            } else {
                assertFalse("A denied state must explain how to recover: mask=$mask", state.missingPermissionMessage.isNullOrBlank())
            }
        }
    }

    @Test
    fun missingBatteryExemptionCannotBeHiddenByGrantedNotifications() {
        val state = allowed.copy(batteryExempt = false)
        assertFalse(state.canRun)
        assertTrue(state.missingPermissionMessage.orEmpty().contains("电池"))
    }

    @Test
    fun deniedRuntimeNotificationPermissionHasItsOwnRecoveryMessage() {
        val state = allowed.copy(notificationPermissionGranted = false)
        assertFalse(state.canRun)
        assertTrue(state.missingPermissionMessage.orEmpty().contains("通知"))
    }

    @Test
    fun disabledAppNotificationsCannotBeHiddenByAnEnabledChannel() {
        val state = allowed.copy(notificationsEnabled = false)
        assertFalse(state.canRun)
        assertTrue(state.missingPermissionMessage.orEmpty().contains("通知"))
    }

    @Test
    fun blockedBackgroundChannelCannotBeHiddenByAppNotificationPermission() {
        val state = allowed.copy(channelEnabled = false)
        assertFalse(state.canRun)
        assertTrue(state.missingPermissionMessage.orEmpty().contains("渠道"))
    }

    private val allowed = BackgroundRunningPermissionState(
        batteryExempt = true,
        notificationPermissionGranted = true,
        notificationsEnabled = true,
        channelEnabled = true
    )
}
