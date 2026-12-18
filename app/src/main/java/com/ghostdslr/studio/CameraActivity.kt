package com.ghostdslr.studio

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.graphics.Matrix
import android.util.Size
import android.view.View
import android.widget.FrameLayout
import androidx.camera.core.ImageAnalysis
import java.nio.ByteOrder
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.extensions.ExtensionMode
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class CameraActivity : ComponentActivity() {
    private lateinit var viewFinder: PreviewView
    private lateinit var proPanel: LinearLayout
    private lateinit var aiPanel: LinearLayout
    private var imageCapture: ImageCapture? = null
    private var camera: Camera? = null
    private var cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
    private var flashMode = ImageCapture.FLASH_MODE_OFF
    private var timerSeconds = 0
    private var gridEnabled = false
    private lateinit var gridOverlay: View
    private val mainHandler = Handler(Looper.getMainLooper())
    private var torchEnabled = false
    private var currentMode = "PHOTO"
    private var portraitStatus: TextView? = null
    private var portraitToggleButton: Button? = null
    private var portraitEnabled = false
    private var portraitBlurStrength = 12
    private var portraitApertureLabel = "f/2.8"
    private var hardwarePortraitActive = false
    private var photochromEnabled = false
    private var photographicStyle = "NATURAL"
    private val photographicStyles = listOf("NATURAL", "VIVID", "WARM", "COOL", "RICH")
    private var photochromButton: Button? = null
    private lateinit var photochromOverlay: ImageView
    private lateinit var portraitOverlay: ImageView
    private val portraitFrameInFlight = AtomicBoolean(false)
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var imageAnalysis: ImageAnalysis? = null

    private val permissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else {
            Toast.makeText(this, "Camera permission is required to take photos", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        portraitBlurStrength = savedInstanceState?.getInt("portrait_blur_strength", 12) ?: 12
        window.statusBarColor = android.graphics.Color.rgb(8, 12, 20)
        window.navigationBarColor = android.graphics.Color.rgb(8, 12, 20)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.rgb(12, 14, 20))
            setPadding(dp(18), dp(12), dp(18), dp(16))
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ghost_dslr)
            contentDescription = "Ghost DSLR Studio logo"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(9) })
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@CameraActivity).apply {
                text = "GHOST DSLR"
                textSize = 17f
                setTextColor(android.graphics.Color.WHITE)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                letterSpacing = 0.06f
            })
            addView(TextView(this@CameraActivity).apply {
                text = "STUDIO  •  CAMERA"
                textSize = 9f
                setTextColor(android.graphics.Color.rgb(0, 191, 255))
                letterSpacing = 0.12f
            })
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        lateinit var flashButton: Button
        flashButton = smallButton("Flash OFF") {
            flashMode = when (flashMode) {
                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                else -> ImageCapture.FLASH_MODE_OFF
            }
            imageCapture?.flashMode = flashMode
            flashButton.text = "Flash " + when (flashMode) {
                ImageCapture.FLASH_MODE_AUTO -> "AUTO"
                ImageCapture.FLASH_MODE_ON -> "ON"
                else -> "OFF"
            }
        }
        header.addView(flashButton)
        root.addView(header)

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modes.addView(smallButton("PHOTO") { showMode("PHOTO") }, LinearLayout.LayoutParams(0, dp(44), 1f))
        modes.addView(smallButton("PRO") { showMode("PRO") }, LinearLayout.LayoutParams(0, dp(44), 1f))
        modes.addView(smallButton("PORTRAIT") { showMode("PORTRAIT") }, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(modes)

        photochromButton = smallButton("STYLE • NATURAL") {
            val index = photographicStyles.indexOf(photographicStyle)
            photographicStyle = photographicStyles[(index + 1) % photographicStyles.size]
            photochromEnabled = photographicStyle != "NATURAL"
            photochromButton?.text = "STYLE • $photographicStyle"
            photochromOverlay.visibility = if (photochromEnabled) View.VISIBLE else View.GONE
            startCamera()
            Toast.makeText(this, "Photographic Style: $photographicStyle", Toast.LENGTH_SHORT).show()
        }
        root.addView(photochromButton, LinearLayout.LayoutParams(-1, dp(42)))

        val quickControls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var timerButton: Button
        timerButton = smallButton("Timer OFF") {
            timerSeconds = when (timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }
            timerButton.text = "Timer " + if (timerSeconds == 0) "OFF" else "${timerSeconds}s"
        }
        quickControls.addView(timerButton, LinearLayout.LayoutParams(0, dp(38), 1f))
        lateinit var gridButton: Button
        gridButton = smallButton("Grid OFF") {
            gridEnabled = !gridEnabled
            gridOverlay.visibility = if (gridEnabled) View.VISIBLE else View.GONE
            gridButton.text = if (gridEnabled) "Grid ON" else "Grid OFF"
        }
        quickControls.addView(gridButton, LinearLayout.LayoutParams(0, dp(38), 1f))
        root.addView(quickControls)

        viewFinder = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            setOnTouchListener { _, event ->
                if (event.action == android.view.MotionEvent.ACTION_UP) {
                    val point = viewFinder.meteringPointFactory.createPoint(event.x, event.y)
                    val action = FocusMeteringAction.Builder(point)
                        .setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                    camera?.cameraControl?.startFocusAndMetering(action)
                    true
                } else true
            }
        }
        val previewFrame = FrameLayout(this)
        previewFrame.addView(viewFinder, FrameLayout.LayoutParams(-1, -1))
        gridOverlay = object : View(this) {
            private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(150, 255, 255, 255)
                strokeWidth = dp(1).toFloat()
                style = Paint.Style.STROKE
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                for (i in 1..2) {
                    val x = w * i / 3f
                    val y = h * i / 3f
                    canvas.drawLine(x, 0f, x, h, gridPaint)
                    canvas.drawLine(0f, y, w, y, gridPaint)
                }
            }
        }.apply { visibility = View.GONE; isClickable = false }
        previewFrame.addView(gridOverlay, FrameLayout.LayoutParams(-1, -1))
        photochromOverlay = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
            alpha = 0.96f
            isClickable = false
        }
        previewFrame.addView(photochromOverlay, FrameLayout.LayoutParams(-1, -1))
        portraitOverlay = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
            isClickable = false
        }
        previewFrame.addView(portraitOverlay, FrameLayout.LayoutParams(-1, -1))
        root.addView(previewFrame, LinearLayout.LayoutParams(-1, 0, 1f))

        proPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        aiPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        buildProPanel()
        buildAiPanel()
        root.addView(proPanel)
        root.addView(aiPanel)

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        controls.addView(smallButton("Flip") {
            cameraSelector = if (cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA)
                CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            startCamera()
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        controls.addView(smallButton("Torch") {
            torchEnabled = !torchEnabled
            camera?.cameraControl?.enableTorch(torchEnabled)
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        controls.addView(smallButton("● CAPTURE") { takePhoto() }, LinearLayout.LayoutParams(0, dp(54), 1.5f))
        controls.addView(smallButton("Back") { finish() }, LinearLayout.LayoutParams(0, dp(54), 1f))
        root.addView(controls)
        setContentView(root)
        showMode(intent.getStringExtra("open_mode") ?: "PHOTO")

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else permissionRequest.launch(Manifest.permission.CAMERA)
    }

    override fun onDestroy() {
        imageAnalysis?.clearAnalyzer()
        analysisExecutor.shutdown()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("portrait_blur_strength", portraitBlurStrength)
        super.onSaveInstanceState(outState)
    }

    private fun buildProPanel() {
        proPanel.addView(label("PRO CONTROLS • Hardware-supported"))
        proPanel.addView(label("Tap on preview to focus • Exposure compensation"))
        val exposure = SeekBar(this).apply { max = 100; progress = 50 }
        proPanel.addView(exposure)
        exposure.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                val state = camera?.cameraInfo?.exposureState ?: return
                val range = state.exposureCompensationRange
                val index = range.lower + ((range.upper - range.lower) * progress / 100)
                camera?.cameraControl?.setExposureCompensationIndex(index)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        proPanel.addView(label("Zoom"))
        val zoom = SeekBar(this).apply { max = 100; progress = 0 }
        proPanel.addView(zoom)
        zoom.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                val state = camera?.cameraInfo?.zoomState?.value ?: return
                val ratio = state.minZoomRatio + (state.maxZoomRatio - state.minZoomRatio) * progress / 100f
                camera?.cameraControl?.setZoomRatio(ratio)
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
    }

    private fun buildAiPanel() {
        aiPanel.addView(label("PORTRAIT MODE • NATURAL BACKGROUND BLUR"))
        aiPanel.addView(label("Hardware Bokeh is used when supported. Otherwise, on-device person segmentation creates a blurred copy after capture."))
        portraitStatus = label("Portrait mode is checking camera support…")
        aiPanel.addView(portraitStatus)
        aiPanel.addView(label("DEPTH CONTROL • Background blur"))
        val blurValue = label("Blur strength: 12/20 • Aperture look: f/2.8")
        aiPanel.addView(blurValue)
        val blurSlider = SeekBar(this).apply { max = 20; progress = portraitBlurStrength }
        blurSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                portraitBlurStrength = progress.coerceIn(1, 20)
                portraitApertureLabel = when {
                    portraitBlurStrength <= 4 -> "f/8"
                    portraitBlurStrength <= 7 -> "f/5.6"
                    portraitBlurStrength <= 10 -> "f/4"
                    portraitBlurStrength <= 13 -> "f/2.8"
                    portraitBlurStrength <= 16 -> "f/2"
                    else -> "f/1.4"
                }
                blurValue.text = "Blur strength: $portraitBlurStrength/20 • Aperture look: $portraitApertureLabel"
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        aiPanel.addView(blurSlider)
        portraitToggleButton = smallButton("TURN PORTRAIT ON") {
            portraitEnabled = !portraitEnabled
            portraitOverlay.visibility = View.GONE
            updatePortraitToggle()
            portraitStatus?.text = if (portraitEnabled) "Portrait Bokeh requested • Checking hardware support…" else "Portrait Bokeh OFF • Standard camera preview"
            startCamera()
        }
        aiPanel.addView(portraitToggleButton)
    }

    private fun showMode(mode: String) {
        currentMode = mode
        proPanel.visibility = if (mode == "PRO") android.view.View.VISIBLE else android.view.View.GONE
        aiPanel.visibility = if (mode == "PORTRAIT") android.view.View.VISIBLE else android.view.View.GONE
        if (mode == "PORTRAIT") {
            portraitEnabled = true
            updatePortraitToggle()
            portraitStatus?.text = "Checking hardware Bokeh support…"
            startCamera()
        } else if (portraitEnabled) {
            portraitEnabled = false
            updatePortraitToggle()
            startCamera()
        }
    }

    private fun updatePortraitToggle() {
        portraitToggleButton?.text = if (portraitEnabled) "TURN PORTRAIT OFF" else "TURN PORTRAIT ON"
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val baseSelector = cameraSelector
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(viewFinder.surfaceProvider) }
                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(98)
                    .setFlashMode(flashMode)
                    .build()

                val executor = ContextCompat.getMainExecutor(this)
                val extensionsFuture = ExtensionsManager.getInstanceAsync(this, provider)
                extensionsFuture.addListener({
                    try {
                        val extensions = extensionsFuture.get()
                        val useBokeh = portraitEnabled &&
                            extensions.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH)
                        hardwarePortraitActive = useBokeh
                        val activeSelector = if (useBokeh) {
                            extensions.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.BOKEH)
                        } else baseSelector

                        imageAnalysis = if ((photochromEnabled || portraitEnabled) && !useBokeh) {
                            ImageAnalysis.Builder()
                                .setTargetResolution(if (portraitEnabled) Size(360, 270) else Size(480, 360))
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                                .build().also { analysis ->
                                    analysis.setAnalyzer(analysisExecutor) { image ->
                                        try {
                                            if (portraitEnabled && !useBokeh) {
                                                val frameBitmap = imageProxyToBitmap(image)
                                                if (frameBitmap != null &&
                                                    portraitFrameInFlight.compareAndSet(false, true)) {
                                                    SelfieSegmentationEngine.createLivePortraitFrame(
                                                        frameBitmap,
                                                        blurStrength = portraitBlurStrength,
                                                        callbackExecutor = analysisExecutor,
                                                        onSuccess = { processed ->
                                                            frameBitmap.recycle()
                                                            portraitFrameInFlight.set(false)
                                                            runOnUiThread {
                                                                if (!isFinishing && portraitEnabled && !hardwarePortraitActive) {
                                                                    val previous = portraitOverlay.drawable
                                                                    portraitOverlay.setImageBitmap(processed)
                                                                    portraitOverlay.visibility = View.VISIBLE
                                                                    (previous as? android.graphics.drawable.BitmapDrawable)?.bitmap
                                                                        ?.takeIf { it !== processed }?.recycle()
                                                                } else processed.recycle()
                                                            }
                                                        },
                                                        onFailure = {
                                                            frameBitmap.recycle()
                                                            portraitFrameInFlight.set(false)
                                                        }
                                                    )
                                                } else {
                                                    frameBitmap?.recycle()
                                                }
                                                return@setAnalyzer
                                            }
                                            val plane = image.planes[0]
                                            val buffer = plane.buffer
                                            val width = image.width
                                            val height = image.height
                                            val bytes = ByteArray(buffer.remaining())
                                            buffer.get(bytes)
                                            val pixels = IntArray(width * height)
                                            for (y in 0 until height) {
                                                val rowStart = y * plane.rowStride
                                                for (x in 0 until width) {
                                                    val offset = rowStart + x * plane.pixelStride
                                                    if (offset + 2 < bytes.size) {
                                                        val r = bytes[offset].toInt() and 0xff
                                                        val g = bytes[offset + 1].toInt() and 0xff
                                                        val b = bytes[offset + 2].toInt() and 0xff
                                                        pixels[y * width + x] = applyPhotographicStyle(r, g, b, photographicStyle)
                                                    }
                                                }
                                            }
                                            var bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
                                            val rotation = image.imageInfo.rotationDegrees
                                            if (rotation != 0) {
                                                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                                                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                                                bitmap.recycle()
                                                bitmap = rotated
                                            }
                                            runOnUiThread {
                                                if (photochromEnabled && !isFinishing) {
                                                    val previous = photochromOverlay.drawable
                                                    photochromOverlay.setImageBitmap(bitmap)
                                                    (previous as? android.graphics.drawable.BitmapDrawable)?.bitmap?.recycle()
                                                } else bitmap.recycle()
                                            }
                                        } catch (_: Exception) {
                                            // Keep the last valid preview frame if a frame cannot be processed.
                                        } finally {
                                            image.close()
                                        }
                                    }
                                }
                        } else null

                        provider.unbindAll()
                        val useCases = mutableListOf<androidx.camera.core.UseCase>(preview, imageCapture!!)
                        imageAnalysis?.let { useCases.add(it) }
                        camera = provider.bindToLifecycle(this, activeSelector, *useCases.toTypedArray())
                        camera?.cameraControl?.enableTorch(torchEnabled)

                        portraitOverlay.visibility =
                            if (portraitEnabled && !useBokeh) View.VISIBLE else View.GONE
                        if (portraitEnabled) {
                            portraitStatus?.text = if (useBokeh) {
                                "PORTRAIT BOKEH ON • Hardware live portrait effect active"
                            } else {
                                "SOFTWARE PORTRAIT LIVE • On-device AI keeps the detected person sharp and softens the background."
                            }
                        }
                    } catch (e: Exception) {
                        portraitStatus?.text = "Portrait camera setup failed: ${e.message ?: "unknown error"}"
                        Toast.makeText(this, "Camera mode could not start: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }, executor)
            } catch (e: Exception) {
                Toast.makeText(this, "Camera could not start: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    /**
     * Converts CameraX RGBA_8888 analysis frames to a small ARGB bitmap.
     * Rotation and front-camera mirroring keep the overlay aligned with PreviewView.
     */
    private fun imageProxyToBitmap(image: androidx.camera.core.ImageProxy): Bitmap? {
        return try {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer.duplicate()
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val pixels = IntArray(image.width * image.height)
            for (y in 0 until image.height) {
                val rowStart = y * plane.rowStride
                for (x in 0 until image.width) {
                    val offset = rowStart + x * plane.pixelStride
                    if (offset + 2 < bytes.size) {
                        val red = bytes[offset].toInt() and 0xff
                        val green = bytes[offset + 1].toInt() and 0xff
                        val blue = bytes[offset + 2].toInt() and 0xff
                        pixels[y * image.width + x] = Color.rgb(red, green, blue)
                    }
                }
            }
            var bitmap = Bitmap.createBitmap(
                pixels, image.width, image.height, Bitmap.Config.ARGB_8888
            )
            val matrix = Matrix().apply {
                if (image.imageInfo.rotationDegrees != 0) {
                    postRotate(image.imageInfo.rotationDegrees.toFloat())
                }
                if (cameraSelector == CameraSelector.DEFAULT_FRONT_CAMERA) {
                    postScale(-1f, 1f)
                }
            }
            if (!matrix.isIdentity) {
                val transformed = Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
                )
                bitmap.recycle()
                bitmap = transformed
            }
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return Toast.makeText(this, "Camera is starting", Toast.LENGTH_SHORT).show()
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "GhostDSLR_Camera_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GhostDSLRStudio")
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        capture.takePicture(output, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    val savedUri = result.savedUri
                    when {
                        portraitEnabled && !hardwarePortraitActive && savedUri != null ->
                            applySoftwarePortraitCopy(savedUri)
                        photochromEnabled && savedUri != null ->
                            applyPhotochromCopy(savedUri, photographicStyle)
                        else ->
                            Toast.makeText(this@CameraActivity, "Photo saved • Pictures/GhostDSLRStudio", Toast.LENGTH_LONG).show()
                    }
                }
                override fun onError(exception: ImageCaptureException) {
                    Toast.makeText(this@CameraActivity, "Capture failed: ${exception.message}", Toast.LENGTH_LONG).show()
                }
            })
    }

    /**
     * Hardware Bokeh is preferred. On unsupported cameras, keep the original capture
     * and create a separate portrait copy using ML Kit person segmentation on-device.
     * The live preview is intentionally not described as blurred in this fallback mode.
     */
    private fun applySoftwarePortraitCopy(sourceUri: Uri) {
        Thread {
            var source: Bitmap? = null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                val boundsStream = contentResolver.openInputStream(sourceUri)
                    ?: throw IllegalStateException("Could not open captured photo")
                boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

                var sampleSize = 1
                while (bounds.outWidth / sampleSize > 2048 ||
                    bounds.outHeight / sampleSize > 2048) {
                    sampleSize *= 2
                }
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                source = contentResolver.openInputStream(sourceUri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                } ?: throw IllegalStateException("Could not decode captured photo")

                val portraitInput = source
                    ?: throw IllegalStateException("Could not decode captured photo")
                if (portraitInput.width < 256 || portraitInput.height < 256) {
                    throw IllegalArgumentException("Photo is too small for portrait segmentation")
                }
                SelfieSegmentationEngine.createPortraitBlur(
                    portraitInput,
                    blurStrength = portraitBlurStrength,
                    onSuccess = { portraitBitmap ->
                        try {
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME,
                                    "GhostDSLR_Portrait_${System.currentTimeMillis()}.jpg")
                                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GhostDSLRStudio")
                            }
                            val target = contentResolver.insert(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                            ) ?: throw IllegalStateException("Could not create portrait image")
                            val saved = contentResolver.openOutputStream(target)?.use { stream ->
                                portraitBitmap.compress(Bitmap.CompressFormat.JPEG, 96, stream)
                            } ?: false
                            if (!saved) {
                                contentResolver.delete(target, null, null)
                                throw IllegalStateException("Could not save portrait image")
                            }
                            runOnUiThread {
                                Toast.makeText(
                                    this,
                                    "Original + Software Portrait copy saved • Pictures/GhostDSLRStudio",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        } catch (error: Exception) {
                            runOnUiThread {
                                Toast.makeText(
                                    this,
                                    "Original saved; portrait copy failed: ${error.message ?: "save error"}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        } finally {
                            portraitBitmap.recycle()
                            source?.recycle()
                            source = null
                        }
                    },
                    onFailure = { error ->
                        runOnUiThread {
                            Toast.makeText(
                                this,
                                "Original saved; portrait segmentation failed: ${error.message ?: "processing error"}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        source?.recycle()
                        source = null
                    }
                )
            } catch (error: OutOfMemoryError) {
                source?.recycle()
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Original saved; not enough memory to create portrait copy",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (error: Exception) {
                source?.recycle()
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Original saved; portrait copy failed: ${error.message ?: "processing error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun applyPhotochromCopy(sourceUri: Uri, style: String) {
        Thread {
            var bitmap: Bitmap? = null
            try {
                bitmap = contentResolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it) }
                    ?: throw IllegalStateException("Could not read captured photo")
                val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                val row = IntArray(bitmap.width)
                for (y in 0 until bitmap.height) {
                    bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
                    for (x in row.indices) {
                        val pixel = row[x]
                        val r = Color.red(pixel)
                        val g = Color.green(pixel)
                        val b = Color.blue(pixel)
                        row[x] = applyPhotographicStyle(r, g, b, style)
                    }
                    output.setPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
                }
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "GhostDSLR_${style}_${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GhostDSLRStudio")
                }
                val target = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create Photochrom image")
                contentResolver.openOutputStream(target)?.use { stream ->
                    if (!output.compress(Bitmap.CompressFormat.JPEG, 96, stream)) {
                        throw IllegalStateException("Could not encode Photochrom image")
                    }
                } ?: throw IllegalStateException("Could not save Photochrom image")
                output.recycle()
                runOnUiThread {
                    Toast.makeText(this, "Original + $style style copy saved • Pictures/GhostDSLRStudio", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Original saved; Photochrom failed: ${e.message ?: "processing error"}", Toast.LENGTH_LONG).show()
                }
            } catch (e: OutOfMemoryError) {
                runOnUiThread {
                    Toast.makeText(this, "Original saved; photo too large for Photochrom processing", Toast.LENGTH_LONG).show()
                }
            } finally {
                bitmap?.recycle()
            }
        }.start()
    }

    /**
     * Subtle photographic-style colour science. Presets adjust saturation, contrast
     * and white balance while preserving luminance; NATURAL is a pixel-identical pass-through.
     */
    private fun applyPhotographicStyle(red: Int, green: Int, blue: Int, style: String): Int {
        if (style == "NATURAL") return Color.rgb(red, green, blue)
        val r = red.toFloat()
        val g = green.toFloat()
        val b = blue.toFloat()
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val (saturation, contrast, warmShift, coolShift) = when (style) {
            "VIVID" -> floatArrayOf(1.24f, 1.035f, 0f, 0f)
            "WARM" -> floatArrayOf(1.08f, 1.025f, 9f, -7f)
            "COOL" -> floatArrayOf(1.06f, 1.025f, -6f, 9f)
            "RICH" -> floatArrayOf(1.14f, 1.13f, 2f, -2f)
            else -> floatArrayOf(1f, 1f, 0f, 0f)
        }
        fun channel(value: Float, shift: Float): Int {
            val saturated = luma + (value - luma) * saturation
            val contrasted = (saturated - 127.5f) * contrast + 127.5f + shift
            return contrasted.toInt().coerceIn(0, 255)
        }
        return Color.rgb(channel(r, warmShift), channel(g, 0f), channel(b, coolShift))
    }

    private fun smallButton(textValue: String, action: () -> Unit) = Button(this).apply {
        text = textValue
        isAllCaps = false
        textSize = 11f
        setOnClickListener { action() }
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 11f
        setTextColor(android.graphics.Color.WHITE)
        setPadding(dp(2), dp(2), dp(2), dp(2))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
