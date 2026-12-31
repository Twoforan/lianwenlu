package com.lianwenqi.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lianwenqi.app.AcceptedTermsRule
import com.lianwenqi.app.LianWenQiApplication
import com.lianwenqi.app.MainActivity
import com.lianwenqi.app.data.GroupFilterPage
import com.lianwenqi.app.data.SortMode
import com.lianwenqi.app.data.entity.OutlineItem
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the production recomposer and Android accessibility; no Compose test clock interceptors. */
@RunWith(AndroidJUnit4::class)
class OutlineUpdateAccessibilityDeviceTest {
    @get:Rule val terms = AcceptedTermsRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private fun find(text: String, contains: Boolean = false): AccessibilityNodeInfo? {
        fun visit(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            val value = node.text?.toString().orEmpty()
            val description = node.contentDescription?.toString().orEmpty()
            val matches = if (contains) value.contains(text) || description.contains(text)
                else value == text || description == text || value.lineSequence().any { it == text }
            if (matches && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) visit(node.getChild(i))?.let { return it }
            return null
        }
        automation.clearCache()
        return visit(automation.rootInActiveWindow)
    }
    private fun waitUntil(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(80)
        }
        fun dump(node: AccessibilityNodeInfo?, depth: Int = 0): String {
            if (node == null) return ""
            val current = " ".repeat(depth) + "text=${node.text} description=${node.contentDescription} selected=${node.isSelected} actions=${node.actionList}\n"
            return current + (0 until node.childCount).joinToString("") { dump(node.getChild(it), depth + 1) }
        }
        val app = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
        File(app.getExternalFilesDir(null), "mumu-accessibility-failure.txt").writeText(dump(automation.rootInActiveWindow))
        fail(message)
    }
    private fun act(text: String, long: Boolean = false, contains: Boolean = false) {
        waitUntil("Missing accessible node: $text") { find(text, contains) != null }
        var node = find(text, contains)
        val action = if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        while (node != null && node.actionList.none { it.id == action }) node = node.parent
        assertNotNull("No action for $text", node)
        val bounds = android.graphics.Rect()
        node!!.getBoundsInScreen(bounds)
        val x = if (long) bounds.left + 32f else bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val downAt = SystemClock.uptimeMillis()
        val down = android.view.MotionEvent.obtain(downAt, downAt, android.view.MotionEvent.ACTION_DOWN, x, y, 0)
        down.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        assertTrue(automation.injectInputEvent(down, true))
        down.recycle()
        SystemClock.sleep(if (long) 750 else 80)
        val up = android.view.MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, x, y, 0)
        up.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        assertTrue(automation.injectInputEvent(up, true))
        up.recycle()
        instrumentation.waitForIdleSync()
        SystemClock.sleep(300)
    }
    private fun shot(app: Context, name: String) {
        automation.takeScreenshot().let { image ->
            File(app.getExternalFilesDir(null), "mumu-$name.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            image.recycle()
        }
    }
    @Test fun realMainActivityBatchMoveAndDeletePersistWithoutComposeClock() {
        val app = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
        val container = app.container
        var book = 0L
        var scenario: ActivityScenario<MainActivity>? = null
        try {
            val ids = runBlocking {
                container.prefs.groupFilter(GroupFilterPage.BOOKSHELF, container.appScope).select(null).join()
                container.prefs.setShelfPreviewMode(false)
                container.prefs.setListMode(true)
                container.prefs.setSortMode(SortMode.TIME.name)
                container.prefs.setSortAsc(false)
                book = container.bookRepository.createBook("MuMu accessibility fixture", "Owned device test", null, 0,
                    "卷%n", "章%n", null)
                listOf("CHARACTER", "CHARACTER", "WORLD").mapIndexed { i, category ->
                    container.outlineRepository.insertOutline(OutlineItem(bookId = book, category = category,
                        title = "MuMu outline $i", content = "owned fixture $i"))
                }
            }
            val currentVersionCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(
                app.packageManager.getPackageInfo(app.packageName, 0)
            )
            app.getSharedPreferences("update_announcement", Context.MODE_PRIVATE).edit()
                .putLong("last_version_code", currentVersionCode)
                .putLong("acknowledged_version_code", currentVersionCode).commit()
            scenario = ActivityScenario.launch(MainActivity::class.java)
            act("MuMu accessibility fixture", contains = true)
            act("大纲")
            act("人设")
            act("已整理3条大纲", long = true, contains = true)
            act("全选当前分类")
            waitUntil("Expected current-label selection count") { find("已选择2条大纲", true) != null }
            shot(app, "outline-selection-real-main-accessibility")
            act("移动大纲")
            act("世界观")
            waitUntil("Move did not persist") { runBlocking { ids.take(2).all { container.outlineRepository.getById(it)?.category == "WORLD" } } }
            waitUntil("Move did not leave selection mode") { find("全选当前分类") == null }
            act("世界观")
            act("已整理3条大纲", long = true, contains = true)
            act("全选当前分类")
            waitUntil("Expected all three world entries selected") { find("已选择3条大纲", true) != null }
            act("删除大纲")
            act("取消")
            runBlocking { assertTrue(ids.all { container.outlineRepository.getById(it) != null }) }
            act("删除大纲")
            shot(app, "outline-delete-confirmation-real-main")
            act("删除")
            waitUntil("Delete did not persist") { runBlocking { ids.all { container.outlineRepository.getById(it) == null } } }
            waitUntil("Delete did not update footer") { find("已整理0条大纲", true) != null }
        } finally {
            scenario?.close()
            if (book > 0) runBlocking { container.bookRepository.deleteBook(book) }
        }
    }
}
