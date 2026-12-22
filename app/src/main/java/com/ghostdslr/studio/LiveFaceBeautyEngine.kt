package com.ghostdslr.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Path
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.Executor

/**
 * Lightweight on-device live face softening.
 * ML Kit supplies face rectangles; a restrained, feathered blend softens detail
 * inside each face region. It does not claim semantic blemish removal.
 */
object LiveFaceBeautyEngine {
    private val options = FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
        .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
        .build()
    private val detector: FaceDetector by lazy { FaceDetection.getClient(options) }

    fun process(
        source: Bitmap,
        executor: Executor,
        onSuccess: (Bitmap) -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        detector.process(InputImage.fromBitmap(source, 0))
            .addOnSuccessListener(executor) { faces ->
                try {
                    if (faces.isEmpty()) {
                        onSuccess(source.copy(Bitmap.Config.ARGB_8888, false))
                        return@addOnSuccessListener
                    }
                    val smallW = (source.width / 4).coerceAtLeast(1)
                    val smallH = (source.height / 4).coerceAtLeast(1)
                    val small = Bitmap.createScaledBitmap(source, smallW, smallH, true)
                    val softened = Bitmap.createScaledBitmap(small, source.width, source.height, true)
                    if (small !== source) small.recycle()
                    val output = source.copy(Bitmap.Config.ARGB_8888, true)
                    val canvas = Canvas(output)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = 52 // subtle ~20% smoothing; retain natural skin texture
                    }
                    for (face in faces) {
                        val box = Rect(face.boundingBox)
                        val padX = (box.width() * 0.12f).toInt()
                        val padY = (box.height() * 0.12f).toInt()
                        box.inset(-padX, -padY)
                        box.left = box.left.coerceIn(0, source.width)
                        box.top = box.top.coerceIn(0, source.height)
                        box.right = box.right.coerceIn(0, source.width)
                        box.bottom = box.bottom.coerceIn(0, source.height)
                        if (box.width() < 2 || box.height() < 2) continue
                        val oval = Path().apply {
                            addOval(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), Path.Direction.CW)
                        }
                        val save = canvas.save()
                        canvas.clipPath(oval)
                        canvas.drawBitmap(softened, 0f, 0f, paint)
                        canvas.restoreToCount(save)
                    }
                    softened.recycle()
                    onSuccess(output)
                } catch (error: Exception) {
                    onFailure(error)
                }
            }
            .addOnFailureListener(executor) { error -> onFailure(error) }
    }

    fun close() {
        detector.close()
    }
}
