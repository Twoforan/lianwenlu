package com.lianwenqi.app.background

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.lianwenqi.app.AcceptedTermsRule
import com.lianwenqi.app.agent.background.AgentTaskRecoveryWorker
import com.lianwenqi.app.agent.background.AgentTaskWorker
import com.lianwenqi.app.background.style.StyleDistillationWorker
import com.lianwenqi.app.creativepersona.background.CreativePersonaWorker
import com.lianwenqi.app.update.UpdateDownloadWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FirstUseWorkerTest {
    @get:Rule val terms = AcceptedTermsRule(accepted = false)

    @Test
    fun beforeAcceptanceDefersQueuedWorkAndSkipsRecoveryScan() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // 不提供任务参数，确保未同意时在读取或处理具体任务前即返回。
        val queued = listOf(
            TestListenableWorkerBuilder<AgentTaskWorker>(context).build(),
            TestListenableWorkerBuilder<CreativePersonaWorker>(context).build(),
            TestListenableWorkerBuilder<StyleDistillationWorker>(context).build(),
            TestListenableWorkerBuilder<UpdateDownloadWorker>(context).build()
        )
        for (worker in queued) {
            assertEquals(worker.javaClass.simpleName, ListenableWorker.Result.retry(), worker.doWork())
        }
        val scan = TestListenableWorkerBuilder<AgentTaskRecoveryWorker>(context).build()
        assertEquals(ListenableWorker.Result.success(), scan.doWork())
    }
}
