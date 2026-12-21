package com.fitstudy.app.ui.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.fitstudy.app.android.computeInSampleSize
import com.fitstudy.app.android.exifTransformFor
import java.io.ByteArrayInputStream

actual fun decodeProgressPhotoBitmap(bytes: ByteArray): ImageBitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val options = BitmapFactory.Options().apply {
        inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight)
    }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val transform = exifTransformFor(orientation)
    if (transform.isIdentity) {
        return decoded.asImageBitmap()
    }
    val matrix = Matrix().apply {
        if (transform.rotationDegrees != 0f) postRotate(transform.rotationDegrees)
        if (transform.scaleX != 1f || transform.scaleY != 1f) postScale(transform.scaleX, transform.scaleY)
    }
    val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (transformed !== decoded) decoded.recycle()
    return transformed.asImageBitmap()
}
