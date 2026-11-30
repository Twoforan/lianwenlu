package com.lianwenqi.app.ui.screens

import android.app.Activity
import android.app.ActivityManager
import android.app.Instrumentation
import android.content.Context
import android.content.IntentFilter
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.appContainer
import com.lianwenqi.app.ai.AiClient
import com.lianwenqi.app.ai.ChatTurn
import com.lianwenqi.app.ai.ModelEndpoint
import com.lianwenqi.app.data.entity.ChatRole
import com.lianwenqi.app.data.entity.Provider
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.lianwenqi.app.background.BackgroundRunningService
import com.lianwenqi.app.background.withRequest
import com.lianwenqi.app.ui.theme.LianWenQiTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses only this app's preference and battery exemption; restores both after each test. */
@RunWith(AndroidJUnit4::class)
class BackgroundRunningSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val container get() = context.appContainer
    private val controller get() = container.backgroundRunningController
    private var originalEnabled = false
    private var originalPermission = false

    @Before
    fun saveState() = runBlocking {
        originalEnabled = container.prefs.backgroundRunning.first()
        originalPermission = isBackgroundRunningPermissionGranted(context)
        controller.setEnabled(false).getOrThrow()
    }

    @After
    fun restoreState() = runBlocking {
        controller.setEnabled(false).getOrThrow()
        setPermission(originalPermission)
        controller.setEnabled(originalEnabled && originalPermission).getOrThrow()
    }

    @Test
    fun deniedPermissionKeepsSwitchOffAndExplainsHowToAllowIt() = runBlocking {
        setPermission(false)
        assertTrue(controller.setEnabled(true).isFailure)
        assertFalse(container.prefs.backgroundRunning.first())
        showPage()
        compose.onNode(isToggleable()).assertIsOff().performClick()
        compose.onNodeWithText("需要允许后台运行").assertIsDisplayed()
        compose.onNodeWithText("稍后").performClick()
        compose.onNode(isToggleable()).assertIsOff()
        assertFalse(hasForegroundService())
    }

    @Test
    fun grantedPermissionEnablesDirectlyAndRevocationOnResumeDisablesIt() = runBlocking {
        setPermission(true)
        showPage()
        compose.onNode(isToggleable()).assertIsOff().performClick()
        awaitPreference(true)
        compose.onNode(isToggleable()).assertIsOn()
        assertFalse("An enabled idle setting must not start a service", hasForegroundService())
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        setPermission(false)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        awaitPreference(false)
        compose.onNode(isToggleable()).assertIsOff()
        compose.onNodeWithText("后台权限未允许").assertIsDisplayed()
        Unit
    }

    @Test
    fun pendingEnableSurvivesSavedStateRestoreAfterPermissionGrant() = runBlocking {
        setPermission(false)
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
            setPermission(true)
            restoration.emulateSavedInstanceStateRestore()
            awaitPreference(true)
            compose.onNode(isToggleable()).assertIsOn()
            assertFalse(hasForegroundService())
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun concurrentRequestsStayProtectedInBackgroundUntilTheLastOneCompletes() = runBlocking {
        setPermission(true)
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
            awaitService(true)
            second = controller.begin()
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            finish.complete(Unit)
            withTimeout(10_000) { request.await() }
            assertTrue("The second live request must retain foreground protection", hasForegroundService())
            controller.end(second)
            second = null
            awaitService(false)
            assertTrue("Completing requests must preserve the user's enabled setting", container.prefs.backgroundRunning.first())
        } finally {
            finish.complete(Unit)
            withTimeout(10_000) { request.await() }
            second?.let { controller.end(it) }
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }
    }

    @Test
    fun turningOffDuringARequestReleasesProtectionWithoutCancellingTheRequest() = runBlocking {
        setPermission(true)
        controller.setEnabled(true).getOrThrow()
        val token = controller.begin()
        try {
            awaitService(true)
            controller.setEnabled(false).getOrThrow()
            awaitService(false)
            assertFalse(container.prefs.backgroundRunning.first())
            assertTrue(controller.error.value == null)
        } finally {
            controller.end(token)
        }
    }

    @Test
    fun aiClientMockStreamCompletesWhileActivityIsStoppedAndReleasesService() = runBlocking {
        setPermission(true)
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
            awaitService(true)
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(hasForegroundService())
            releaseResponse.countDown()
            val result = withTimeout(10_000) { request.await() }
            assertTrue(result.error?.userMessage, result.success)
            assertTrue(result.content == "background-ok")
            awaitService(false)
        } finally {
            releaseResponse.countDown()
            withTimeout(10_000) { request.await() }
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            http.dispatcher.executorService.shutdown()
            http.connectionPool.evictAll()
        }
    }

    private fun showPage() {
        compose.setContent { LianWenQiTheme { BackgroundRunningSettingsScreen(onBack = {}) } }
        compose.waitForIdle()
    }

    private fun setPermission(granted: Boolean) {
        val operation = if (granted) "+" else "-"
        val descriptor = instrumentation.uiAutomation.executeShellCommand(
            "cmd deviceidle whitelist $operation${context.packageName}"
        )
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
        assertTrue("Battery exemption did not reach the requested state", isBackgroundRunningPermissionGranted(context) == granted)
    }

    private suspend fun awaitPreference(expected: Boolean) = withTimeout(10_000) {
        container.prefs.backgroundRunning.first { it == expected }
    }

    private suspend fun awaitService(expected: Boolean) = withTimeout(10_000) {
        while (hasForegroundService() != expected) delay(50)
    }

    @Suppress("DEPRECATION")
    private fun hasForegroundService(): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == BackgroundRunningService::class.java.name && it.foreground
        }
    }
}
