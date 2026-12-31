package com.lianwenqi.app.agent.data.entity

import com.lianwenqi.desktop.AgentWritePolicy

internal object AgentWritePermissionPolicy {
    val ASK_EVERY_TIME = AgentWritePolicy.ASK_EVERY_TIME.name
    val BATCH_CONFIRM = AgentWritePolicy.BATCH_CONFIRM.name
    val AUTO_ALLOW_NORMAL = AgentWritePolicy.AUTO_ALLOW_NORMAL.name
}
