package com.lianwenqi.app.ui.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** 仅在点击入口时复制窗口，不让平时的页面绘制依赖离屏图层。 */
internal suspend fun captureReaderSource(view: View): ImageBitmap? {
    var context: Context = view.context
    while (context is ContextWrapper && context !is Activity) context = context.baseContext
    val window = (context as? Activity)?.window ?: return null
    if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) return null
    val location = IntArray(2)
    view.getLocationInWindow(location)
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { continuation ->
        try {
            PixelCopy.request(window, Rect(location[0], location[1], location[0] + view.width, location[1] + view.height), bitmap, { result ->
                if (continuation.isActive) {
                    if (result == PixelCopy.SUCCESS) continuation.resume(bitmap.asImageBitmap())
                    else { bitmap.recycle(); continuation.resume(null) }
                } else bitmap.recycle()
            }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) {
            bitmap.recycle()
            if (continuation.isActive) continuation.resume(null)
        }
    }
}
