package com.example.jarvis

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream

object ScreenGrabber {
    var resultCode = 0
    var data: Intent? = null

    fun capture(ctx: Context, onDone: (ByteArray?) -> Unit) {
        val d = data ?: return onDone(null)
        val mpm = ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mpm.getMediaProjection(resultCode, d) ?: return onDone(null)
        val metrics = ctx.resources.displayMetrics
        val w = metrics.widthPixels / 2
        val h = metrics.heightPixels / 2
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        val vd = proj.createVirtualDisplay("vision", w, h, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, Handler(Looper.getMainLooper()))
        reader.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            val plane = img.planes[0]
            val padded = Bitmap.createBitmap(
                w + (plane.rowStride - plane.pixelStride * w) / plane.pixelStride, h, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(plane.buffer)
            img.close()
            vd.release()
            proj.stop()
            r.close()
            val bmp = Bitmap.createBitmap(padded, 0, 0, w, h)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
            onDone(out.toByteArray())
        }, Handler(Looper.getMainLooper()))
    }
}
