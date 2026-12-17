package com.ghostdslr.studio

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions

/**
 * On-device person segmentation.
 * Returns an ARGB mask: opaque white = foreground person, transparent = background.
 * The source photo is not modified or uploaded.
 */
object SelfieSegmentationEngine {
    private val options = SelfieSegmenterOptions.Builder()
        .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
        .enableRawSizeMask()
        .build()

    private val segmenter by lazy { Segmentation.getClient(options) }

    fun createPersonMask(
        source: Bitmap,
        onSuccess: (Bitmap) -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        if (source.width < 256 || source.height < 256) {
            onFailure(IllegalArgumentException("Photo must be at least 256 x 256 pixels"))
            return
        }
        segmenter.process(InputImage.fromBitmap(source, 0))
            .addOnSuccessListener { mask ->
                try {
                    onSuccess(maskToBitmap(mask))
                } catch (error: Exception) {
                    onFailure(error)
                }
            }
            .addOnFailureListener { error -> onFailure(error) }
    }

    private fun maskToBitmap(mask: SegmentationMask): Bitmap {
        val width = mask.width
        val height = mask.height
        val buffer = mask.buffer
        buffer.rewind()
        val pixels = IntArray(width * height)
        for (i in pixels.indices) {
            val alpha = (buffer.float.coerceIn(0f, 1f) * 255f).toInt()
            pixels[i] = Color.argb(alpha, 255, 255, 255)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    fun close() {
        segmenter.close()
    }
}