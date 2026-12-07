package io.github.impostor343.luma.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Keeps poster / cover images inside the app's own private storage.
 *
 * Why: the Android photo picker only gives a TEMPORARY link to the picked image. After the app is
 * closed that link stops working, so covers vanished on the next launch. A copy saved in the
 * app's own folder (filesDir/covers) stays until the app is uninstalled or its data is cleared.
 */
object CoverImageStore {
    private const val DIR = "covers"
    private const val OUT_WIDTH = 600
    private const val OUT_HEIGHT = 900 // posters are 2:3

    /** Reads a picked image (downsized, EXIF-rotated) so the crop screen stays smooth and memory-safe. */
    fun loadForCrop(context: Context, uri: Uri, maxSide: Int = 2048): Bitmap? = try {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            if (decoded == null) {
                null
            } else {
                val rotation = runCatching {
                    resolver.openInputStream(uri)?.use { stream ->
                        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                            else -> 0f
                        }
                    } ?: 0f
                }.getOrDefault(0f)
                if (rotation == 0f) decoded
                else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(rotation) }, true)
            }
        }
    } catch (t: Throwable) {
        null
    }

    /**
     * Crops [source] to the given rectangle (bitmap pixels), shrinks it to poster size, saves it as a
     * JPEG in the app's private folder and returns a file:// address that can be stored in the database.
     */
    fun saveCropped(context: Context, source: Bitmap, x: Float, y: Float, width: Float, height: Float): String? = try {
        val left = x.roundToInt().coerceIn(0, source.width - 1)
        val top = y.roundToInt().coerceIn(0, source.height - 1)
        val w = width.roundToInt().coerceIn(1, source.width - left)
        val h = height.roundToInt().coerceIn(1, source.height - top)
        val cropped = Bitmap.createBitmap(source, left, top, w, h)
        val finalBitmap = if (w > OUT_WIDTH) Bitmap.createScaledBitmap(cropped, OUT_WIDTH, OUT_HEIGHT, true) else cropped
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val file = File(dir, "cover_${UUID.randomUUID().toString().take(12)}.jpg")
        FileOutputStream(file).use { finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        Uri.fromFile(file).toString()
    } catch (t: Throwable) {
        null
    }
}
