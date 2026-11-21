package fumi.day.literalcamera

import android.content.ContentResolver
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageProxy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PhotoSaver {
    const val JPEG_QUALITY = 95
    private const val RELATIVE_PATH = "DCIM"

    private fun fileName(): String =
        "lc_" + SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date()) + ".jpg"

    private fun newValues(pending: Boolean) = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName())
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PATH)
        if (pending) put(MediaStore.Images.Media.IS_PENDING, 1)
    }

    /** カラー撮影: CameraXが生JPEGを直接MediaStoreへ書く(再圧縮なし)。 */
    fun colorOutput(resolver: ContentResolver): ImageCapture.OutputFileOptions =
        ImageCapture.OutputFileOptions.Builder(
            resolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            newValues(pending = false),
        ).build()

    /** モノクロ撮影: デコード→回転焼き込み+グレー化→JPEG95で再エンコード。 */
    fun saveMono(resolver: ContentResolver, image: ImageProxy): Uri {
        val bytes = image.use { img ->
            val buf = img.planes[0].buffer
            ByteArray(buf.remaining()).also { buf.get(it) } to img.imageInfo.rotationDegrees
        }
        val src = BitmapFactory.decodeByteArray(bytes.first, 0, bytes.first.size)
        val matrix = Matrix().apply { postRotate(bytes.second.toFloat()) }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (rotated !== src) src.recycle()
        val out = Bitmap.createBitmap(rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        Canvas(out).drawBitmap(rotated, 0f, 0f, paint)
        rotated.recycle()

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, newValues(pending = true))
            ?: error("MediaStore insert failed")
        try {
            resolver.openOutputStream(uri)!!.use { out.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        } finally {
            out.recycle()
        }
        return uri
    }
}
