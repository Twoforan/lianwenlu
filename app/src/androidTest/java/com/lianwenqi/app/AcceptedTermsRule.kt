package com.lianwenqi.app

import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource

/** 仅替换测试进程内的状态，不写入设备的同意记录，也不触发应用启动恢复。 */
class AcceptedTermsRule(private val accepted: Boolean = true) : ExternalResource() {
    private val app get() = ApplicationProvider.getApplicationContext<LianWenQiApplication>()
    private val field = LianWenQiApplication::class.java.getDeclaredField("acceptedTerms").apply {
        isAccessible = true
    }
    private var previous = false

    override fun before() {
        previous = field.getBoolean(app)
        field.setBoolean(app, accepted)
    }

    override fun after() {
        field.setBoolean(app, previous)
    }
}
