package com.fitstudy.app.android

import android.media.ExifInterface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CameraXGhostCaptureTest {

    @Test
    fun computeInSampleSize_scalesDownLargeImagesAndPreservesSmallOrInvalidDimensions() {
        val sample4k = computeInSampleSize(width = 4000, height = 3000, maxDim = 1440)
        assertTrue(sample4k == 2 || sample4k == 4, "Expected 2 or 4, got $sample4k")
        assertEquals(4, sample4k)
        assertTrue(4000 / sample4k <= 1440)
        assertTrue(3000 / sample4k <= 1440)

        assertEquals(2, computeInSampleSize(width = 2400, height = 1800, maxDim = 1440))
        assertEquals(1, computeInSampleSize(width = 800, height = 600, maxDim = 1440))
        assertEquals(1, computeInSampleSize(width = 1440, height = 1440, maxDim = 1440))
        assertEquals(1, computeInSampleSize(width = 0, height = 600, maxDim = 1440))
        assertEquals(1, computeInSampleSize(width = -100, height = -200, maxDim = 1440))
    }

    @Test
    fun exifTransformFor_mapsOrientationsToExpectedRotationAndFlip() {
        assertEquals(
            ExifTransform(rotationDegrees = 0f, scaleX = 1f, scaleY = 1f),
            exifTransformFor(ExifInterface.ORIENTATION_NORMAL)
        )
        assertEquals(
            ExifTransform(rotationDegrees = 90f, scaleX = 1f, scaleY = 1f),
            exifTransformFor(ExifInterface.ORIENTATION_ROTATE_90)
        )
        assertEquals(
            ExifTransform(rotationDegrees = 180f, scaleX = 1f, scaleY = 1f),
            exifTransformFor(ExifInterface.ORIENTATION_ROTATE_180)
        )
        assertEquals(
            ExifTransform(rotationDegrees = 270f, scaleX = 1f, scaleY = 1f),
            exifTransformFor(ExifInterface.ORIENTATION_ROTATE_270)
        )
        assertEquals(
            ExifTransform(rotationDegrees = 0f, scaleX = -1f, scaleY = 1f),
            exifTransformFor(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)
        )
        assertEquals(
            ExifTransform(rotationDegrees = 0f, scaleX = 1f, scaleY = -1f),
            exifTransformFor(ExifInterface.ORIENTATION_FLIP_VERTICAL)
        )
        assertEquals(
            ExifTransform(rotationDegrees = 90f, scaleX = -1f, scaleY = 1f),
            exifTransformFor(ExifInterface.ORIENTATION_TRANSPOSE)
        )
        assertEquals(
            ExifTransform(rotationDegrees = 270f, scaleX = -1f, scaleY = 1f),
            exifTransformFor(ExifInterface.ORIENTATION_TRANSVERSE)
        )
    }
}
