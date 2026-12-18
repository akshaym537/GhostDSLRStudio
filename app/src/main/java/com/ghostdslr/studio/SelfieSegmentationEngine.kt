package com.ghostdslr.studio

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * On-device person segmentation.
 * Returns an ARGB mask: opaque white = foreground person, transparent = background.
 * The source photo is not modified or uploaded.
 */
object SelfieSegmentationEngine {
    private val photoProcessingExecutor = Executors.newSingleThreadExecutor()
    private val options = SelfieSegmenterOptions.Builder()
        .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
        .enableRawSizeMask()
        .build()

    private val segmenter by lazy { Segmentation.getClient(options) }

    // A separate STREAM_MODE client is used only for the live preview fallback.
    private val previewOptions = SelfieSegmenterOptions.Builder()
        .setDetectorMode(SelfieSegmenterOptions.STREAM_MODE)
        .enableRawSizeMask()
        .build()
    private val previewSegmenter by lazy { Segmentation.getClient(previewOptions) }

    /**
     * Produces one low-resolution live preview frame with the detected person sharp
     * and the background softened. Caller controls frame rate and owns the input bitmap.
     */
    fun createLivePortraitFrame(
        source: Bitmap,
        blurStrength: Int = 12,
        callbackExecutor: Executor,
        onSuccess: (Bitmap) -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        if (source.width < 128 || source.height < 128) {
            onFailure(IllegalArgumentException("Preview frame is too small"))
            return
        }
        previewSegmenter.process(InputImage.fromBitmap(source, 0))
            .addOnSuccessListener(callbackExecutor) { mask ->
                try {
                    val maskBitmap = maskToBitmap(mask)
                    val scaledMask = if (maskBitmap.width == source.width &&
                        maskBitmap.height == source.height) maskBitmap
                    else Bitmap.createScaledBitmap(maskBitmap, source.width, source.height, true)
                        .also { if (it !== maskBitmap) maskBitmap.recycle() }

                    val small = Bitmap.createScaledBitmap(
                        source,
                        (source.width / (24 - blurStrength.coerceIn(1, 20))).coerceAtLeast(1),
                        (source.height / (24 - blurStrength.coerceIn(1, 20))).coerceAtLeast(1),
                        true
                    )
                    val blurred = Bitmap.createScaledBitmap(small, source.width, source.height, true)
                    small.recycle()

                    val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                    val sourceRow = IntArray(source.width)
                    val blurRow = IntArray(source.width)
                    val maskRow = IntArray(source.width)
                    for (y in 0 until source.height) {
                        source.getPixels(sourceRow, 0, source.width, 0, y, source.width, 1)
                        blurred.getPixels(blurRow, 0, source.width, 0, y, source.width, 1)
                        scaledMask.getPixels(maskRow, 0, source.width, 0, y, source.width, 1)
                        for (x in 0 until source.width) {
                            val confidence = (Color.alpha(maskRow[x]) / 255f).coerceIn(0f, 1f)
                            val foreground = confidence * confidence * (3f - 2f * confidence)
                            val background = 1f - foreground
                            val sharp = sourceRow[x]
                            val soft = blurRow[x]
                            sourceRow[x] = Color.rgb(
                                (Color.red(sharp) * foreground + Color.red(soft) * background).toInt(),
                                (Color.green(sharp) * foreground + Color.green(soft) * background).toInt(),
                                (Color.blue(sharp) * foreground + Color.blue(soft) * background).toInt()
                            )
                        }
                        output.setPixels(sourceRow, 0, source.width, 0, y, source.width, 1)
                    }
                    blurred.recycle()
                    scaledMask.recycle()
                    onSuccess(output)
                } catch (error: Exception) {
                    onFailure(error)
                }
            }
            .addOnFailureListener(callbackExecutor) { error -> onFailure(error) }
    }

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
        blurStrength: Int = 12,
        onSuccess: (Bitmap) -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        if (source.width < 256 || source.height < 256) {
            onFailure(IllegalArgumentException("Photo must be at least 256 x 256 pixels"))
            return
        }
        segmenter.process(InputImage.fromBitmap(source, 0))
            .addOnSuccessListener(photoProcessingExecutor) { mask ->
                try {
                    val scaledMask = if (mask.width == source.width && mask.height == source.height) {
                        maskToBitmap(mask)
                    } else {
                        Bitmap.createScaledBitmap(maskToBitmap(mask), source.width, source.height, true)
                    }
                    val divisor = 24 - blurStrength.coerceIn(1, 20)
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
            .addOnFailureListener(photoProcessingExecutor) { error -> onFailure(error) }
    }

    fun close() {
        segmenter.close()
        previewSegmenter.close()
    }
}