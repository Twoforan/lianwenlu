package com.lianwenqi.app.ai

/** Only text messages are built by the shared outline planner. */
data class ChatTurn(val role: String, val content: String, val images: List<String> = emptyList())
