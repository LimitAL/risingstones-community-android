package top.cxmeow.risingstones.feature.dynamic.ui.compose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import top.cxmeow.risingstones.feature.dynamic.domain.DynamicImageUploadInput

internal enum class DynamicImageReadFailure { Unsupported, TooLarge, Unreadable }
internal class DynamicImageReadException(val failure: DynamicImageReadFailure) : Exception()

internal suspend fun readDynamicImage(context: Context, uri: Uri): DynamicImageUploadInput = try {
    prepareDynamicPublishingImage(context, uri)
} catch (error: DynamicPublishingImagePreparationException) {
    throw DynamicImageReadException(
        if (error.tooLarge) DynamicImageReadFailure.TooLarge else DynamicImageReadFailure.Unsupported,
    )
}

internal suspend fun readDynamicImageBytes(input: InputStream): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8_192)
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = input.read(buffer)
        if (count < 0) break
        if (output.size().toLong() + count > DynamicImageUploadInput.MaximumDynamicImageBytes) {
            throw DynamicImageReadException(DynamicImageReadFailure.TooLarge)
        }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

internal fun decodeDynamicImage(input: DynamicImageUploadInput, maximumDimension: Int): Bitmap {
    require(maximumDimension > 0)
    val bytes = input.copyBytes()
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw DynamicImageReadException(DynamicImageReadFailure.Unsupported)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maximumDimension) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample })
        ?: throw DynamicImageReadException(DynamicImageReadFailure.Unreadable)
    val matrix = dynamicExifOrientationMatrix(bytes)
    return try {
        if (matrix.isIdentity) decoded else Bitmap.createBitmap(
            decoded, 0, 0, decoded.width, decoded.height, matrix, true
        ).also { if (it !== decoded) decoded.recycle() }
    } catch (error: Exception) {
        decoded.recycle()
        throw error
    }
}
