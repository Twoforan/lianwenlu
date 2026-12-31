package com.lianwenqi.app.ui.screens

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.Instrumentation
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.AcceptedTermsRule
import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.background.BackgroundRunningController
import com.lianwenqi.app.background.BackgroundRunningPermissions
import com.lianwenqi.app.background.BackgroundRunningReceiver
import com.lianwenqi.app.background.BackgroundRunningService
import com.lianwenqi.app.background.withRequest
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Restores this app's preference, battery exemption, runtime notification grant, AppOps and channel.
 * Android 13+ permission changes use PermissionManager's CTS/local-test API with skipKillUid=true;
 * ordinary pm revoke/UiAutomation.revokeRuntimePermission would kill the instrumentation process.
 */
@RunWith(AndroidJUnit4::class)
class BackgroundRunningSettingsTest {
    @get:Rule val terms = AcceptedTermsRule()
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val container get() = context.appContainer
    private val controller get() = container.backgroundRunningController
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private var originalEnabled = false
    private var originalBatteryExempt = false
    private var originalNotificationPermissionGranted = false
    private var originalNotificationUidAppOp = "default"
    private var originalNotificationPackageAppOp = "default"
    private var originalChannel: NotificationChannel? = null
    private var channelImportanceChanged = false

    @Before
    fun saveState() = runBlocking<Unit> {
        originalEnabled = container.prefs.backgroundRunning.first()
        originalBatteryExempt = batteryExempt()
        originalNotificationPermissionGranted = hasRuntimeNotificationPermission()
        originalChannel = notifications.getNotificationChannel(BackgroundRunningPermissions.CHANNEL_ID)
        val notificationAppOps = shell("cmd appops get ${context.packageName} POST_NOTIFICATION")
        originalNotificationUidAppOp = Regex("Uid mode: POST_NOTIFICATION: ([a-z]+)")
            .find(notificationAppOps)?.groupValues?.get(1) ?: "default"
        originalNotificationPackageAppOp = Regex("(?m)^ *POST_NOTIFICATION: ([a-z]+)")
            .find(notificationAppOps)?.groupValues?.get(1) ?: "default"
        controller.setEnabled(false).getOrThrow()
        awaitProtection(false)
    }

    @After
    fun restoreState() = runBlocking<Unit> {
        try {
            controller.setEnabled(false).getOrThrow()
            awaitProtection(false)
        } finally {
            try {
                val savedChannel = originalChannel
                if (savedChannel == null) {
                    notifications.deleteNotificationChannel(BackgroundRunningPermissions.CHANNEL_ID)
                } else if (channelImportanceChanged) {
                    updateChannelAsSystem(savedChannel)
                }
            } finally {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        setNotificationsAllowed(originalNotificationPermissionGranted)
                    }
                } finally {
                    try {
                        shell("cmd appops set --uid ${context.packageName} POST_NOTIFICATION $originalNotificationUidAppOp")
                        shell("cmd appops set ${context.packageName} POST_NOTIFICATION $originalNotificationPackageAppOp")
                    } finally {
                        setBatteryExempt(originalBatteryExempt)
                        if (originalEnabled) {
                            // A previously valid opt-in is restored through the checked public API.
                            controller.setEnabled(true).getOrThrow()
                        } else {
                            container.prefs.setBackgroundRunning(false)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun deniedPermissionKeepsSwitchOffAndExplainsHowToAllowIt() = runBlocking<Unit> {
        allowAllPermissions()
        setBatteryExempt(false)
        assertTrue(controller.setEnabled(true).isFailure)
        assertFalse(container.prefs.backgroundRunning.first())
        showPage()
        compose.onNode(isToggleable()).assertIsOff().performClick()
        compose.onNodeWithText("需要允许后台运行").assertIsDisplayed()
        compose.onNodeWithText("稍后").performClick()
        compose.onNode(isToggleable()).assertIsOff()
        awaitProtection(false)
    }

    @Test
    fun grantedPermissionStartsIdleServiceAndRevocationOnResumeDisablesIt() = runBlocking<Unit> {
        allowAllPermissions()
        showPage()
        compose.onNode(isToggleable()).assertIsOff().performClick()
        awaitPreference(true)
        awaitProtection(true)
        compose.onNode(isToggleable()).assertIsOn()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        setBatteryExempt(false)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        awaitPreference(false)
        awaitProtection(false)
        compose.onNode(isToggleable()).assertIsOff()
        compose.onAllNodesWithText("未允许", substring = true).onFirst().assertIsDisplayed()
    }

    @Test
    fun pendingEnableSurvivesSavedStateRestoreAfterPermissionGrant() = runBlocking<Unit> {
        allowAllPermissions()
        setBatteryExempt(false)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { LianWenQiTheme { BackgroundRunningSettingsScreen(onBack = {}) } }
        val monitor = instrumentation.addMonitor(
            IntentFilter(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                addDataScheme("package")
            },
            Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null),
            true
        )
        try {
            compose.onNode(isToggleable()).performClick()
            compose.onNode(hasText("去设置") and hasAnyAncestor(isDialog())).performClick()
            compose.waitForIdle()
            assertTrue("The app must request its battery exemption settings", monitor.hits > 0)
            assertFalse(container.prefs.backgroundRunning.first())
            setBatteryExempt(true)
            restoration.emulateSavedInstanceStateRestore()
            awaitPreference(true)
            awaitProtection(true)
            compose.onNode(isToggleable()).assertIsOn()
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun enablingWhileIdlePostsOngoingForegroundNotificationUntilExplicitlyDisabled() = runBlocking<Unit> {
        allowAllPermissions()
        controller.setEnabled(true).getOrThrow()
        awaitProtection(true)
        val notification = backgroundNotification()!!
        assertEquals("ai_generation_background", notification.channelId)
        assertTrue("The notification must be ongoing", notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue("Android must mark it as a foreground-service notification", notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0)
        assertTrue("An idle service must not repeatedly alert", notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(Notification.CATEGORY_SERVICE, notification.category)
        assertNotNull("Tapping the notification must reopen the app", notification.contentIntent)
        assertEquals(1, notifications.activeNotifications.count {
            it.notification.channelId == BackgroundRunningPermissions.CHANNEL_ID
        })
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        try {
            controller.refresh()
            controller.restore().getOrThrow()
            awaitProtection(true)
            assertTrue(container.prefs.backgroundRunning.first())
            controller.setEnabled(false).getOrThrow()
            awaitPreference(false)
            awaitProtection(false)
        } finally {
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }

    @Test
    fun concurrentRequestsAndLastCompletionRetainEnabledIdleService() = runBlocking<Unit> {
        allowAllPermissions()
        controller.setEnabled(true).getOrThrow()
        val finish = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        val request = container.appScope.async {
            controller.withRequest {
                entered.complete(Unit)
                finish.await()
            }
        }
        var second: Long? = null
        try {
            withTimeout(10_000) { entered.await() }
            awaitProtection(true)
            second = controller.begin()
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            finish.complete(Unit)
            withTimeout(10_000) { request.await() }
            awaitProtection(true)
            controller.end(second)
            second = null
            awaitProtection(true)
            assertTrue("Completing the last request must preserve the enabled idle service", controller.running.value)
            assertTrue(container.prefs.backgroundRunning.first())
        } finally {
            finish.complete(Unit)
            withTimeout(10_000) { request.await() }
            second?.let { controller.end(it) }
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }

    @Test
    fun turningOffDuringARequestReleasesProtectionWithoutCancellingTheRequest() = runBlocking<Unit> {
        allowAllPermissions()
        controller.setEnabled(true).getOrThrow()
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val request = container.appScope.async {
            controller.withRequest {
                entered.complete(Unit)
                finish.await()
                "request-finished"
            }
        }
        try {
            withTimeout(10_000) { entered.await() }
            awaitProtection(true)
            controller.setEnabled(false).getOrThrow()
            awaitProtection(false)
            assertFalse(container.prefs.backgroundRunning.first())
            assertTrue("Switching off must not cancel the independent AI request", request.isActive)
            finish.complete(Unit)
            assertEquals("request-finished", withTimeout(10_000) { request.await() })
            awaitProtection(false)
            assertTrue(controller.error.value == null)
        } finally {
            finish.complete(Unit)
            withTimeout(10_000) { request.await() }
        }
    }

    @Test
    fun aiClientMockStreamCompletesWhileActivityIsStoppedAndRetainsIdleService() = runBlocking<Unit> {
        allowAllPermissions()
        controller.setEnabled(true).getOrThrow()
        val entered = CompletableDeferred<Unit>()
        val releaseResponse = CountDownLatch(1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            entered.complete(Unit)
            check(releaseResponse.await(20, TimeUnit.SECONDS)) { "Test response was not released" }
            val stream = "data: {\"choices\":[{\"delta\":{\"content\":\"background-ok\"}}]}\n\n" +
                "data: [DONE]\n\n"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(stream.toResponseBody("text/event-stream".toMediaType())).build()
        }.build()
        val client = AiClient(http, controller)
        val request = container.appScope.async {
            client.chat(
                ModelEndpoint(
                    provider = Provider(name = "background-test", baseUrl = "https://example.invalid/v1"),
                    apiKey = "test-only",
                    modelName = "test-only"
                ),
                listOf(ChatTurn(ChatRole.USER, "test")),
                onDelta = { _, _ -> }
            )
        }
        try {
            withTimeout(10_000) { entered.await() }
            awaitProtection(true)
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(hasForegroundService())
            releaseResponse.countDown()
            val result = withTimeout(10_000) { request.await() }
            assertTrue(result.error?.userMessage, result.success)
            assertEquals("background-ok", result.content)
            awaitProtection(true)
            assertTrue("A real completed AiClient request must retain user consent", container.prefs.backgroundRunning.first())
            assertTrue(backgroundNotification()!!.flags and Notification.FLAG_ONGOING_EVENT != 0)
            controller.setEnabled(false).getOrThrow()
            awaitProtection(false)
        } finally {
            releaseResponse.countDown()
            try {
                withTimeout(10_000) { request.await() }
            } finally {
                compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
                http.dispatcher.executorService.shutdown()
                http.connectionPool.evictAll()
            }
        }
    }

    @Test
    fun readChecksAndroid13RuntimeNotificationPermissionIndependentlyOfOtherGrants() = runBlocking<Unit> {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        allowAllPermissions()
        val actual = BackgroundRunningPermissions.read(context)
        assertTrue(actual.notificationPermissionGranted)
        assertTrue(actual.notificationsEnabled)
        setNotificationsAllowed(false)
        val denied = BackgroundRunningPermissions.read(context)
        assertFalse(denied.notificationPermissionGranted)
        assertFalse("The system app notification switch must reflect the real denial", denied.notificationsEnabled)
        assertFalse(denied.canRun)
        assertEquals(actual.batteryExempt, denied.batteryExempt)
        assertEquals(actual.channelEnabled, denied.channelEnabled)
        assertFalse(denied.missingPermissionMessage.isNullOrBlank())
    }

    @Test
    fun disabledAppNotificationsRejectEnableAndClearSavedConsent() = runBlocking<Unit> {
        allowAllPermissions()
        setNotificationsAllowed(false)
        val denied = BackgroundRunningPermissions.read(context)
        assertTrue(denied.batteryExempt)
        assertFalse("The real app notification switch must be consulted", denied.notificationsEnabled)
        assertFalse(denied.canRun)
        container.prefs.setBackgroundRunning(true)
        assertTrue(controller.setEnabled(true).isFailure)
        awaitPreference(false)
        awaitProtection(false)
    }

    @Test
    fun blockedChannelSurvivesEnsureChannelAndRejectsEnable() = runBlocking<Unit> {
        allowAllPermissions()
        setChannelImportance(NotificationManager.IMPORTANCE_NONE)
        BackgroundRunningPermissions.ensureChannel(context)
        val denied = BackgroundRunningPermissions.read(context)
        assertTrue(denied.batteryExempt)
        assertTrue(denied.notificationPermissionGranted)
        assertTrue("A blocked channel must be detected separately from the app switch", denied.notificationsEnabled)
        assertFalse(denied.channelEnabled)
        assertFalse(denied.canRun)
        assertEquals(NotificationManager.IMPORTANCE_NONE, notifications.getNotificationChannel("ai_generation_background").importance)
        assertTrue(controller.setEnabled(true).isFailure)
        awaitPreference(false)
        awaitProtection(false)
    }

    @Test
    fun revokingAppNotificationsWhileActivityIsStoppedStopsServiceAndClearsConsent() = runBlocking<Unit> {
        allowAllPermissions()
        controller.setEnabled(true).getOrThrow()
        awaitProtection(true)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        try {
            setNotificationsAllowed(false)
            // No refresh/resume: the running service must notice revoked permission itself.
            awaitPreference(false)
            awaitProtection(false)
        } finally {
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }

    @Test
    fun blockingChannelWhileActivityIsStoppedStopsServiceAndClearsConsent() = runBlocking<Unit> {
        allowAllPermissions()
        controller.setEnabled(true).getOrThrow()
        awaitProtection(true)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        try {
            setChannelImportance(NotificationManager.IMPORTANCE_NONE)
            awaitPreference(false)
            awaitProtection(false)
        } finally {
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }

    @Test
    fun restoreStartsIdleServiceFromSavedConsentAndCompletePermissions() = runBlocking<Unit> {
        prepareSavedConsentRestore()
        // Exercise the same persisted-state entrypoint used after process start, boot and upgrade.
        container.prefs.setBackgroundRunning(true)
        controller.restore().getOrThrow()
        awaitProtection(true)
        assertTrue(container.prefs.backgroundRunning.first())
    }

    @Test
    fun restoreWithCompletePermissionsDoesNothingWithoutSavedConsent() = runBlocking<Unit> {
        allowAllPermissions()
        controller.restore().getOrThrow()
        awaitProtection(false)
        assertFalse(container.prefs.backgroundRunning.first())
    }

    @Test
    fun restoreClearsSavedConsentWhenBatteryExemptionIsMissing() = runBlocking<Unit> {
        prepareSavedConsentRestore()
        setBatteryExempt(false)
        container.prefs.setBackgroundRunning(true)
        controller.restore()
        awaitPreference(false)
        awaitProtection(false)
    }

    @Test
    fun restoreClearsSavedConsentWhenAppNotificationsAreDisabled() = runBlocking<Unit> {
        prepareSavedConsentRestore()
        setNotificationsAllowed(false)
        container.prefs.setBackgroundRunning(true)
        controller.restore()
        awaitPreference(false)
        awaitProtection(false)
    }

    @Test
    fun restoreClearsSavedConsentWhenBackgroundChannelIsBlocked() = runBlocking<Unit> {
        prepareSavedConsentRestore()
        setChannelImportance(NotificationManager.IMPORTANCE_NONE)
        container.prefs.setBackgroundRunning(true)
        controller.restore()
        awaitPreference(false)
        awaitProtection(false)
    }

    @Test
    fun stickyNullIntentRetainsEnabledIdleServiceAndItsNotification() = runBlocking<Unit> {
        allowAllPermissions()
        controller.setEnabled(true).getOrThrow()
        awaitProtection(true)
        // Re-enter Android's real Service instance rather than constructing an unattached Service.
        val service = currentService()
        var restartMode = Service.START_NOT_STICKY
        instrumentation.runOnMainSync {
            restartMode = service.onStartCommand(null, 0, 1)
        }
        assertEquals("A system recreation must request sticky restoration", Service.START_STICKY, restartMode)
        controller.restore().getOrThrow()
        awaitProtection(true)
        assertTrue(container.prefs.backgroundRunning.first())
    }

    @Test
    @Suppress("DEPRECATION")
    fun manifestRegistersRecoveryForBootAndPackageReplacement() {
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            val receivers = context.packageManager.queryBroadcastReceivers(
                Intent(action).setPackage(context.packageName),
                0
            )
            assertTrue("Missing recovery receiver for $action", receivers.any {
                it.activityInfo.name == BackgroundRunningReceiver::class.java.name
            })
        }
        assertEquals(
            PackageManager.PERMISSION_GRANTED,
            context.packageManager.checkPermission(Manifest.permission.RECEIVE_BOOT_COMPLETED, context.packageName)
        )
    }

    private fun showPage() {
        compose.setContent { LianWenQiTheme { BackgroundRunningSettingsScreen(onBack = {}) } }
        compose.waitForIdle()
    }

    private suspend fun prepareSavedConsentRestore() {
        allowAllPermissions()
        // A process-local failure latch may belong to a preceding denial test. Explicit enable
        // resets it before restoring saved consent, as a fresh process would start without it.
        controller.setEnabled(true).getOrThrow()
        awaitProtection(true)
        controller.setEnabled(false).getOrThrow()
        awaitProtection(false)
    }

    private suspend fun allowAllPermissions() {
        setBatteryExempt(true)
        setNotificationsAllowed(true)
        BackgroundRunningPermissions.ensureChannel(context)
        if (notifications.getNotificationChannel(BackgroundRunningPermissions.CHANNEL_ID).importance == NotificationManager.IMPORTANCE_NONE) {
            setChannelImportance(NotificationManager.IMPORTANCE_LOW)
        }
        val permissions = BackgroundRunningPermissions.read(context)
        assertTrue("Device did not allow the requested test permissions: $permissions", permissions.canRun)
    }

    private fun batteryExempt(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    private fun setBatteryExempt(granted: Boolean) {
        val operation = if (granted) "+" else "-"
        shell("cmd deviceidle whitelist $operation${context.packageName}")
        assertEquals("Battery exemption did not reach the requested state", granted, batteryExempt())
    }

    private fun hasRuntimeNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private suspend fun setNotificationsAllowed(allowed: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (hasRuntimeNotificationPermission() != allowed) {
                if (allowed) {
                    instrumentation.uiAutomation.grantRuntimePermission(
                        context.packageName, Manifest.permission.POST_NOTIFICATIONS
                    )
                } else {
                    // This CTS/local-test API sets skipKillUid=true. Ordinary revokeRuntimePermission
                    // would terminate this instrumentation before it could assert service cleanup.
                    instrumentation.uiAutomation.adoptShellPermissionIdentity()
                    try {
                        val managerClass = Class.forName("android.permission.PermissionManager")
                        val manager = context.getSystemService(managerClass)
                        // UserHandle.getIdentifier is not exposed by the public Android SDK.
                        val userHandle = Process.myUserHandle()
                        val userId = userHandle.javaClass.getMethod("getIdentifier").invoke(userHandle) as Int
                        managerClass.getMethod(
                            "revokePostNotificationPermissionWithoutKillForTest",
                            String::class.java,
                            Int::class.javaPrimitiveType
                        ).invoke(manager, context.packageName, userId)
                    } finally {
                        instrumentation.uiAutomation.dropShellPermissionIdentity()
                    }
                }
            }
        } else {
            // Before the runtime permission, the app notification switch is backed by AppOps.
            val mode = if (allowed) "allow" else "ignore"
            shell("cmd appops set --uid ${context.packageName} POST_NOTIFICATION $mode")
            shell("cmd appops set ${context.packageName} POST_NOTIFICATION $mode")
        }
        withTimeout(5_000) {
            while (notifications.areNotificationsEnabled() != allowed ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    hasRuntimeNotificationPermission() != allowed)) {
                delay(50)
            }
        }
        assertEquals("The real system notification switch did not reach the requested state", allowed, notifications.areNotificationsEnabled())
    }

    private fun setChannelImportance(importance: Int) {
        assumeTrue("System channel mutation requires shell-permission adoption on Android 10+", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        BackgroundRunningPermissions.ensureChannel(context)
        val channel = notifications.getNotificationChannel(BackgroundRunningPermissions.CHANNEL_ID)
        channel.importance = importance
        channelImportanceChanged = true
        updateChannelAsSystem(channel)
        assertEquals("Channel importance did not reach the requested state", importance, notifications.getNotificationChannel(channel.id).importance)
    }

    /** Settings uses this system API; an ordinary createNotificationChannel cannot undo a block. */
    private fun updateChannelAsSystem(channel: NotificationChannel) {
        instrumentation.uiAutomation.adoptShellPermissionIdentity()
        try {
            val getService = NotificationManager::class.java.getDeclaredMethod("getService")
            val service = getService.invoke(null)
            val update = Class.forName("android.app.INotificationManager").getMethod(
                "updateNotificationChannelForPackage",
                String::class.java,
                Int::class.javaPrimitiveType,
                NotificationChannel::class.java
            )
            update.invoke(service, context.packageName, Process.myUid(), channel)
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    private fun shell(command: String): String {
        val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
        val output = ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
        assertFalse("Shell command failed: $command\n$output", output.contains("Exception") || output.contains("Error:"))
        return output
    }

    private suspend fun awaitPreference(expected: Boolean) = withTimeout(20_000) {
        container.prefs.backgroundRunning.first { it == expected }
    }

    private suspend fun awaitProtection(expected: Boolean) = withTimeout(20_000) {
        while (hasForegroundService() != expected || controller.running.value != expected ||
            (backgroundNotification() != null) != expected) {
            delay(50)
        }
    }

    private fun backgroundNotification(): Notification? = notifications.activeNotifications
        .firstOrNull { it.notification.channelId == BackgroundRunningPermissions.CHANNEL_ID }?.notification

    private fun currentService(): BackgroundRunningService {
        val field = BackgroundRunningController::class.java.getDeclaredField("service")
        field.isAccessible = true
        return field.get(controller) as? BackgroundRunningService
            ?: error("The controller did not retain the real running service")
    }

    @Suppress("DEPRECATION")
    private fun hasForegroundService(): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == BackgroundRunningService::class.java.name && it.foreground
        }
    }
}
