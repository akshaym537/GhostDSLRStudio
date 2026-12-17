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

    /**
     * Creates a software portrait effect: ML Kit keeps the detected person sharp
     * and a downsampled/upscaled copy softens the background. Processing stays on-device.
     */
    fun createPortraitBlur(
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
                    val scaledMask = if (mask.width == source.width && mask.height == source.height) {
                        maskToBitmap(mask)
                    } else {
                        Bitmap.createScaledBitmap(maskToBitmap(mask), source.width, source.height, true)
                    }
                    val divisor = 12
                    val smallWidth = (source.width / divisor).coerceAtLeast(1)
                    val smallHeight = (source.height / divisor).coerceAtLeast(1)
                    val small = Bitmap.createScaledBitmap(source, smallWidth, smallHeight, true)
                    val blurred = Bitmap.createScaledBitmap(small, source.width, source.height, true)
                    if (small !== blurred) small.recycle()
                    val inputRow = IntArray(source.width)
                    val blurRow = IntArray(source.width)
                    val maskRow = IntArray(source.width)
                    val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                    for (y in 0 until source.height) {
                        source.getPixels(inputRow, 0, source.width, 0, y, source.width, 1)
                        blurred.getPixels(blurRow, 0, source.width, 0, y, source.width, 1)
                        scaledMask.getPixels(maskRow, 0, source.width, 0, y, source.width, 1)
                        for (x in 0 until source.width) {
                            val confidence = (Color.alpha(maskRow[x]) / 255f).coerceIn(0f, 1f)
                            val person = confidence * confidence * (3f - 2f * confidence)
                            val a = inputRow[x]
                            val b = blurRow[x]
                            val inv = 1f - person
                            inputRow[x] = Color.argb(
                                Color.alpha(a),
                                (Color.red(a) * person + Color.red(b) * inv).toInt(),
                                (Color.green(a) * person + Color.green(b) * inv).toInt(),
                                (Color.blue(a) * person + Color.blue(b) * inv).toInt()
                            )
                        }
                        output.setPixels(inputRow, 0, source.width, 0, y, source.width, 1)
                    }
                    blurred.recycle()
                    scaledMask.recycle()
                    onSuccess(output)
                } catch (error: Exception) {
                    onFailure(error)
                }
            }
            .addOnFailureListener { error -> onFailure(error) }
    }

    fun close() {
        segmenter.close()
    }
}