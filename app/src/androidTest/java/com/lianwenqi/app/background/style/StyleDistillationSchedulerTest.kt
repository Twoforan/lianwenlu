package com.lianwenqi.app.background.style

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 后台文风蒸馏调度契约：只验证唯一 Work / 输入标识 / 通知 ID，不发起真实模型请求。 */
@RunWith(AndroidJUnit4::class)
class StyleDistillationSchedulerTest {
    private lateinit var context: Context
    private lateinit var scheduler: WorkManagerStyleDistillationScheduler
    private val workNames = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        scheduler = WorkManagerStyleDistillationScheduler(context)
    }

    @After
    fun tearDown() = runBlocking {
        workNames.forEach { WorkManager.getInstance(context).cancelUniqueWork(it) }
    }

    @Test
    fun sameTaskAndGenerationUsesOneUniqueWorkWithOnlyIdentifiers() = runBlocking {
        val taskId = "style-test-same"
        val generation = 3L
        val name = WorkManagerStyleDistillationScheduler.uniqueName(taskId, generation)
        workNames += name

        scheduler.enqueue(taskId, generation)
        scheduler.enqueue(taskId, generation)

        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get()
        assertEquals(1, infos.size)
    }

    @Test
    fun newGenerationUsesDifferentUniqueWorkAndNotificationId() = runBlocking {
        val taskId = "style-test-generation"
        val first = WorkManagerStyleDistillationScheduler.uniqueName(taskId, 1L)
        val second = WorkManagerStyleDistillationScheduler.uniqueName(taskId, 2L)
        workNames += first
        workNames += second

        scheduler.enqueue(taskId, 1L)
        scheduler.enqueue(taskId, 2L)

        assertNotEquals(first, second)
        assertEquals(1, WorkManager.getInstance(context).getWorkInfosForUniqueWork(first).get().size)
        assertEquals(1, WorkManager.getInstance(context).getWorkInfosForUniqueWork(second).get().size)
        assertNotEquals(
            StyleDistillationNotifications.notificationId(taskId, 1L),
            StyleDistillationNotifications.notificationId(taskId, 2L)
        )
        assertTrue(StyleDistillationNotifications.notificationId(taskId, 1L) >= 43_000)
    }
}
