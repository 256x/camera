package fumi.day.literalcamera

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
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
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PhotoSaver {
    const val JPEG_QUALITY = 95
    const val SAVE_DIR = "DCIM"

    private fun fileName(): String =
        "lc_" + SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date()) + ".jpg"

    private fun newValues(pending: Boolean) = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName())
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, SAVE_DIR)
        if (pending) put(MediaStore.Images.Media.IS_PENDING, 1)
    }

    /** カラー撮影: CameraXが生JPEGを直接MediaStoreへ書く(再圧縮なし)。 */
    fun colorOutput(resolver: ContentResolver): ImageCapture.OutputFileOptions =
        ImageCapture.OutputFileOptions.Builder(
            resolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            newValues(pending = false),
        ).build()

    /** 元JPEGから引き継ぐEXIFタグ(GPSは元々なし)。向き・画素数は別途設定。 */
    private val COPY_TAGS = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_SOFTWARE,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_BRIGHTNESS_VALUE,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_EXPOSURE_MODE,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_FLASH,
    )

    /** 再エンコード後のJPEG(file)へ、元JPEG(original)のEXIFを移す。向きは正位置に正規化。 */
    private fun copyExif(original: ByteArray, file: File, width: Int, height: Int) {
        val from = ExifInterface(ByteArrayInputStream(original))
        val to = ExifInterface(file.absolutePath)
        for (tag in COPY_TAGS) from.getAttribute(tag)?.let { to.setAttribute(tag, it) }
        to.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        to.setAttribute(ExifInterface.TAG_PIXEL_X_DIMENSION, width.toString())
        to.setAttribute(ExifInterface.TAG_PIXEL_Y_DIMENSION, height.toString())
        to.saveAttributes()
    }

    /** モノクロ撮影: デコード→回転焼き込み+グレー化→JPEG95で再エンコード、EXIFは元から引き継ぐ。 */
    fun saveMono(context: Context, image: ImageProxy): Uri {
        val resolver = context.contentResolver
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

        // 一時ファイルへ圧縮→EXIF書き込み→MediaStoreへコピー
        val tmp = File.createTempFile("mono", ".jpg", context.cacheDir)
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, newValues(pending = true))
            ?: error("MediaStore insert failed")
        try {
            tmp.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            copyExif(bytes.first, tmp, out.width, out.height)
            resolver.openOutputStream(uri)!!.use { os -> tmp.inputStream().use { it.copyTo(os) } }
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
            tmp.delete()
            out.recycle()
        }
        return uri
    }
}
