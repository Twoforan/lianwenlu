package com.lianwenqi.app.about

import java.io.File
import java.io.IOException

/** 只记录是否同意，独立于书库、设置备份和软件版本。 */
internal class FirstUseConsent(private val directory: File) {
    private val marker = File(directory, "terms-accepted")

    fun isAccepted(): Boolean = try {
        marker.isFile
    } catch (_: SecurityException) {
        false
    }

    fun accept(): Boolean = try {
        directory.mkdirs()
        // 空文件本身就是确认记录。原子创建也允许多个窗口同时确认。
        marker.createNewFile() || isAccepted()
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
