// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.a11y

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import gg.neighbor.musedive.core.command.Screenshot
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

/** Captures a specific Android 14+ window as a capped JPEG. */
class Screenshotter(private val service: AccessibilityService) {
    private val executor = Dispatchers.IO.asExecutor()

    suspend fun jpeg(windowId: Int, maxSide: Int, quality: Double): Screenshot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return Screenshot.Unavailable("api_level")
        var shot = take(windowId)
        // The system allows about three screenshots a second.
        if (shot is Shot.Failed && shot.code == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
            delay(RETRY_MS)
            shot = take(windowId)
        }
        return when (shot) {
            is Shot.Taken -> encode(shot.bitmap, maxSide, quality)
            is Shot.Failed -> Screenshot.Unavailable(reason(shot.code))
        }
    }

    private sealed class Shot {
        class Taken(val bitmap: Bitmap) : Shot()
        class Failed(val code: Int) : Shot()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun take(windowId: Int): Shot = suspendCancellableCoroutine { cont ->
        service.takeScreenshotOfWindow(windowId, executor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val software = result.hardwareBuffer.use { buffer ->
                    val hardware = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                    try {
                        hardware?.copy(Bitmap.Config.ARGB_8888, false)
                    } finally {
                        hardware?.recycle()
                    }
                }
                if (software == null) cont.resume(Shot.Failed(-1))
                else cont.resume(Shot.Taken(software)) { _, taken, _ -> taken.bitmap.recycle() }
            }

            override fun onFailure(errorCode: Int) {
                if (cont.isActive) cont.resume(Shot.Failed(errorCode))
            }
        })
    }

    private fun encode(bitmap: Bitmap, maxSide: Int, quality: Double): Screenshot {
        val scale = minOf(1.0, maxSide.toDouble() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (scale < 1.0) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, (quality * 100).toInt().coerceIn(1, 100), out)
        val result = Screenshot.Jpeg(out.toByteArray(), scaled.width, scaled.height)
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        return result
    }

    private fun reason(code: Int): String = when (code) {
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "rate_limited"
        SECURE_WINDOW -> "secure_window"
        else -> "failed"
    }

    private companion object {
        const val RETRY_MS = 400L
        /** `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW` (Android 14); a FLAG_SECURE window refuses screenshots. */
        const val SECURE_WINDOW = 6
    }
}
