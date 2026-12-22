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
        automatic: Boolean = false,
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

                    // Slightly expand the foreground mask before blending. This helps
                    // preserve thin edges such as fingers and reduces background bleed.
                    val edgeSafeMask = expandForegroundMask(scaledMask, 3)
                    scaledMask.recycle()
                    val effectiveStrength = if (automatic) automaticBlurStrength(mask) else blurStrength
                    val blurred = createSmoothBackgroundBlur(source, effectiveStrength, preview = true)

                    val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                    val sourceRow = IntArray(source.width)
                    val blurRow = IntArray(source.width)
                    val maskRow = IntArray(source.width)
                    for (y in 0 until source.height) {
                        source.getPixels(sourceRow, 0, source.width, 0, y, source.width, 1)
                        blurred.getPixels(blurRow, 0, source.width, 0, y, source.width, 1)
                        edgeSafeMask.getPixels(maskRow, 0, source.width, 0, y, source.width, 1)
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
                    edgeSafeMask.recycle()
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

    /** Chooses a restrained blur strength from the detected subject coverage. */
    private fun automaticBlurStrength(mask: SegmentationMask): Int {
        val buffer = mask.buffer
        buffer.rewind()
        var total = 0.0
        val count = mask.width * mask.height
        repeat(count) { total += buffer.float.coerceIn(0f, 1f).toDouble() }
        val coverage = if (count == 0) 0.25 else total / count
        // Close-up subjects such as hands produce a weak selfie mask.
        // In that case prefer a stronger background blur rather than a barely visible effect.
        return when {
            coverage > 0.62 -> 12
            coverage > 0.38 -> 15
            coverage > 0.18 -> 18
            else -> 20
        }
    }


    /**
     * Max-filter the foreground alpha a few pixels outward. The existing smoothstep
     * blend feathers this expanded boundary, helping protect narrow foreground edges.
     */
    private fun expandForegroundMask(mask: Bitmap, iterations: Int): Bitmap {
        val width = mask.width
        val height = mask.height
        var current = IntArray(width * height)
        mask.getPixels(current, 0, width, 0, 0, width, height)
        repeat(iterations.coerceIn(1, 4)) {
            val next = current.copyOf()
            for (y in 1 until height - 1) {
                val row = y * width
                for (x in 1 until width - 1) {
                    var maxAlpha = Color.alpha(current[row + x])
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            maxAlpha = maxOf(maxAlpha, Color.alpha(current[(y + dy) * width + x + dx]))
                        }
                    }
                    next[row + x] = Color.argb(maxAlpha, 255, 255, 255)
                }
            }
            current = next
        }
        return Bitmap.createBitmap(current, width, height, Bitmap.Config.ARGB_8888)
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
        automatic: Boolean = false,
        focusX: Float? = null,
        focusY: Float? = null,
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
                    val rawMaskBitmap = maskToBitmap(mask)
                    val scaledMask = if (rawMaskBitmap.width == source.width &&
                        rawMaskBitmap.height == source.height) {
                        rawMaskBitmap
                    } else {
                        Bitmap.createScaledBitmap(rawMaskBitmap, source.width, source.height, true)
                            .also { rawMaskBitmap.recycle() }
                    }
                    // Expand the foreground boundary a few pixels so narrow fingers
                    // are less likely to be softened by an under-segmented mask.
                    val edgeSafeMask = expandForegroundMask(scaledMask, 3)
                    scaledMask.recycle()
                    val effectiveStrength = if (automatic) automaticBlurStrength(mask) else blurStrength
                    val blurred = createSmoothBackgroundBlur(source, effectiveStrength, preview = false)
                    val inputRow = IntArray(source.width)
                    val blurRow = IntArray(source.width)
                    val maskRow = IntArray(source.width)
                    val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                    for (y in 0 until source.height) {
                        source.getPixels(inputRow, 0, source.width, 0, y, source.width, 1)
                        blurred.getPixels(blurRow, 0, source.width, 0, y, source.width, 1)
                        edgeSafeMask.getPixels(maskRow, 0, source.width, 0, y, source.width, 1)
                        for (x in 0 until source.width) {
                            val confidence = (Color.alpha(maskRow[x]) / 255f).coerceIn(0f, 1f)
                            var person = confidence * confidence * (3f - 2f * confidence)
                            if (focusX != null && focusY != null) {
                                val dx = (x.toFloat() / source.width - focusX) * source.width
                                val dy = (y.toFloat() / source.height - focusY) * source.height
                                val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                                // A wider, feathered focus zone helps retain close-up hands and fingers,
                                // which selfie segmentation often classifies as background.
                                val radius = minOf(source.width, source.height) * 0.40f
                                val tapKeep = (1f - (distance / radius).coerceIn(0f, 1f)).coerceIn(0f, 1f)
                                val smoothKeep = tapKeep * tapKeep * (3f - 2f * tapKeep)
                                person = maxOf(person, smoothKeep)
                            }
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
                    edgeSafeMask.recycle()
                    onSuccess(output)
                } catch (error: Exception) {
                    onFailure(error)
                }
            }
            .addOnFailureListener(photoProcessingExecutor) { error -> onFailure(error) }
    }

    /**
     * Builds a smooth, lens-like background blur on a reduced working bitmap.
     * Three box-blur passes approximate a Gaussian while keeping CPU and memory use bounded.
     */
    private fun createSmoothBackgroundBlur(
        source: Bitmap,
        strength: Int,
        preview: Boolean
    ): Bitmap {
        // Work at reduced resolution so full-resolution captures do not create large temporary buffers.
        val divisor = if (preview) 2 else 3
        val width = (source.width / divisor).coerceAtLeast(1)
        val height = (source.height / divisor).coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(source, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        if (small !== source) small.recycle()

        // Three correctly initialized horizontal/vertical box passes approximate a Gaussian blur.
        val radius = (strength.coerceIn(1, 20) * if (preview) 0.55f else 1.15f)
            .toInt().coerceIn(1, if (preview) 5 else 12)
        val temp = IntArray(pixels.size)

        repeat(3) {
            for (y in 0 until height) {
                val row = y * width
                var red = 0L
                var green = 0L
                var blue = 0L
                var count = 0
                for (x in 0..minOf(radius, width - 1)) {
                    val p = pixels[row + x]
                    red += Color.red(p); green += Color.green(p); blue += Color.blue(p)
                    count++
                }
                for (x in 0 until width) {
                    temp[row + x] = Color.rgb(
                        (red / count).toInt(), (green / count).toInt(), (blue / count).toInt()
                    )
                    val removeX = x - radius
                    if (removeX >= 0) {
                        val p = pixels[row + removeX]
                        red -= Color.red(p); green -= Color.green(p); blue -= Color.blue(p)
                        count--
                    }
                    val addX = x + radius + 1
                    if (addX < width) {
                        val p = pixels[row + addX]
                        red += Color.red(p); green += Color.green(p); blue += Color.blue(p)
                        count++
                    }
                }
            }

            for (x in 0 until width) {
                var red = 0L
                var green = 0L
                var blue = 0L
                var count = 0
                for (y in 0..minOf(radius, height - 1)) {
                    val p = temp[y * width + x]
                    red += Color.red(p); green += Color.green(p); blue += Color.blue(p)
                    count++
                }
                for (y in 0 until height) {
                    pixels[y * width + x] = Color.rgb(
                        (red / count).toInt(), (green / count).toInt(), (blue / count).toInt()
                    )
                    val removeY = y - radius
                    if (removeY >= 0) {
                        val p = temp[removeY * width + x]
                        red -= Color.red(p); green -= Color.green(p); blue -= Color.blue(p)
                        count--
                    }
                    val addY = y + radius + 1
                    if (addY < height) {
                        val p = temp[addY * width + x]
                        red += Color.red(p); green += Color.green(p); blue += Color.blue(p)
                        count++
                    }
                }
            }
        }

        val blurredSmall = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        return try {
            Bitmap.createScaledBitmap(blurredSmall, source.width, source.height, true)
        } finally {
            blurredSmall.recycle()
        }
    }

    fun close() {
        segmenter.close()
        previewSegmenter.close()
    }
}