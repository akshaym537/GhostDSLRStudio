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
import androidx.camera.camera2.interop.Camera2Interop
import android.hardware.camera2.CaptureRequest
import java.nio.ByteOrder
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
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
    private var portraitBlurAutomatic = true
    private var portraitFocusX = 0.5f
    private var portraitFocusY = 0.5f
    private var portraitFocusSelected = false
    private var portraitApertureLabel = "f/2.8"
    private var hardwarePortraitActive = false
    private var hardwareBokehBlocked = true
    private var photochromEnabled = false
    private var faceBeautyEnabled = false
    private lateinit var faceBeautyOverlay: ImageView
    private val faceBeautyFrameInFlight = AtomicBoolean(false)
    private var photographicStyle = "NATURAL"
    private val photographicStyles = listOf("NATURAL", "VIVID", "WARM", "COOL", "RICH")
    private var photochromButton: Button? = null
    private lateinit var photochromOverlay: ImageView
    private lateinit var portraitOverlay: ImageView
    private val portraitFrameInFlight = AtomicBoolean(false)
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var imageAnalysis: ImageAnalysis? = null
    private var portraitSettingsScroll: ScrollView? = null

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
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        // iPhone-inspired camera layout: immersive preview, floating controls and a compact mode rail.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(8))
        }
        fun topControl(label: String, action: () -> Unit): TextView =
            TextView(this).apply {
                text = label
                textSize = 17f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setBackground(cameraControlBackground())
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(42)).apply {
                    marginStart = dp(4); marginEnd = dp(4)
                }
            }

        lateinit var flashButton: TextView
        flashButton = topControl("ϟ") {
            flashMode = when (flashMode) {
                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                else -> ImageCapture.FLASH_MODE_OFF
            }
            imageCapture?.flashMode = flashMode
            flashButton.text = when (flashMode) {
                ImageCapture.FLASH_MODE_AUTO -> "Aϟ"
                ImageCapture.FLASH_MODE_ON -> "ϟ"
                else -> "ϟ̸"
            }
        }
        topBar.addView(flashButton)
        lateinit var timerTop: TextView
        timerTop = topControl("◷") {
            timerSeconds = when (timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }
            timerTop.text = if (timerSeconds == 0) "◷" else "${timerSeconds}s"
            Toast.makeText(this, if (timerSeconds == 0) "Timer Off" else "Timer ${timerSeconds}s", Toast.LENGTH_SHORT).show()
        }
        topBar.addView(timerTop)
        topBar.addView(TextView(this).apply {
            text = "EV  0.0"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
        })
        topBar.addView(topControl("✧") {
            faceBeautyEnabled = !faceBeautyEnabled
            if (faceBeautyEnabled) {
                portraitEnabled = false
                hardwareBokehBlocked = false
                if (currentMode == "PORTRAIT") {
                    currentMode = "PHOTO"
                    portraitSettingsScroll?.visibility = View.GONE
                }
            }
            faceBeautyOverlay.visibility = View.GONE
            updatePortraitToggle()
            startCamera()
            Toast.makeText(this, if (faceBeautyEnabled) "Natural Face Beauty ON" else "Face Beauty OFF", Toast.LENGTH_SHORT).show()
        })
        topBar.addView(topControl("▦") {
            gridEnabled = !gridEnabled
            gridOverlay.visibility = if (gridEnabled) View.VISIBLE else View.GONE
            Toast.makeText(this, if (gridEnabled) "Grid On" else "Grid Off", Toast.LENGTH_SHORT).show()
        })
        topBar.addView(topControl("•••") {
            val next = when (photographicStyle) {
                "NATURAL" -> "VIVID"; "VIVID" -> "WARM"; "WARM" -> "COOL"; "COOL" -> "RICH"; else -> "NATURAL"
            }
            photographicStyle = next
            photochromEnabled = next != "NATURAL"
            photochromButton?.text = "STYLE • $next"
            photochromOverlay.visibility = if (photochromEnabled) View.VISIBLE else View.GONE
            startCamera()
            Toast.makeText(this, "Style: $next", Toast.LENGTH_SHORT).show()
        })
        root.addView(topBar)

        viewFinder = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            setOnTouchListener { _, event ->
                if (event.action == android.view.MotionEvent.ACTION_UP) {
                    val point = viewFinder.meteringPointFactory.createPoint(event.x, event.y)
                    val action = FocusMeteringAction.Builder(point)
                        .setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                    camera?.cameraControl?.startFocusAndMetering(action)
                    if (currentMode == "PORTRAIT" && portraitEnabled) {
                        portraitFocusX = (event.x / viewFinder.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        portraitFocusY = (event.y / viewFinder.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        portraitFocusSelected = true
                        portraitStatus?.text = "PRO FOCUS • Subject selected. Capture to keep it sharp and blur the background."
                        Toast.makeText(this@CameraActivity, "PRO focus selected", Toast.LENGTH_SHORT).show()
                    }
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
                for (i in 1..2) {
                    val x = width * i / 3f
                    val y = height * i / 3f
                    canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
                    canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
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
        faceBeautyOverlay = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
            isClickable = false
        }
        previewFrame.addView(faceBeautyOverlay, FrameLayout.LayoutParams(-1, -1))
        root.addView(previewFrame, LinearLayout.LayoutParams(-1, 0, 1f))

        val zoomRail = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(9), 0, dp(7))
        }
        listOf("0.5×", "1×", "2×") .forEachIndexed { index, value ->
            val factor = listOf(0.5f, 1f, 2f)[index]
            zoomRail.addView(TextView(this).apply {
                text = value
                textSize = if (index == 1) 16f else 14f
                typeface = if (index == 1) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
                gravity = Gravity.CENTER
                setTextColor(if (index == 1) Color.rgb(255, 205, 70) else Color.WHITE)
                setOnClickListener {
                    val state = camera?.cameraInfo?.zoomState?.value
                    if (state != null) camera?.cameraControl?.setZoomRatio(factor.coerceIn(state.minZoomRatio, state.maxZoomRatio))
                    zoomRail.childrenTint(Color.WHITE)
                    (it as TextView).setTextColor(Color.rgb(255, 205, 70))
                }
                layoutParams = LinearLayout.LayoutParams(dp(54), dp(38)).apply { marginStart = dp(5); marginEnd = dp(5) }
            })
        }
        root.addView(zoomRail)

        val proPanelHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        proPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        aiPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        buildProPanel()
        buildAiPanel()

        val shutterRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(6))
        }
        shutterRow.addView(topControl("▣") {
            Toast.makeText(this, "Gallery is available from your phone's Photos app", Toast.LENGTH_SHORT).show()
        })
        val shutter = TextView(this).apply {
            text = "●"
            textSize = 42f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(dp(4), Color.WHITE)
            }
            isClickable = true
            isFocusable = true
            contentDescription = "Take photo"
            setOnClickListener {
                isEnabled = false
                animate().cancel()
                animate()
                    .scaleX(0.84f).scaleY(0.84f).alpha(0.78f)
                    .setDuration(75L)
                    .withEndAction {
                        animate()
                            .scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(135L)
                            .withEndAction { isEnabled = true }
                            .start()
                    }
                    .start()
                takePhoto()
            }
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76)).apply {
                marginStart = dp(42); marginEnd = dp(42)
            }
        }
        shutterRow.addView(shutter)
        shutterRow.addView(topControl("⟳") {
            cameraSelector = if (cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA)
                CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            startCamera()
        })
        root.addView(shutterRow)

        val modeRail = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(4))
        }
        val modeNames = listOf("CINEMA", "VIDEO", "PHOTO", "PORTRAIT", "PANO", "PRO")
        modeNames.forEach { mode ->
            val internalMode = when (mode) {
                "PORTRAIT" -> "PORTRAIT"
                "PRO" -> "PRO"
                else -> "PHOTO"
            }
            modeRail.addView(TextView(this).apply {
                text = mode
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(if (mode == "PHOTO") Color.rgb(255, 205, 70) else Color.LTGRAY)
                setPadding(dp(7), dp(8), dp(7), dp(8))
                setOnClickListener {
                    showMode(internalMode)
                    for (i in 0 until modeRail.childCount) {
                        val child = modeRail.getChildAt(i) as TextView
                        child.setTextColor(if (child === this) Color.rgb(255, 205, 70) else Color.LTGRAY)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f)
            })
        }
        root.addView(modeRail)
        root.addView(proPanel)
        // Compact scroll area prevents portrait controls from squeezing the live preview.
        portraitSettingsScroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            visibility = View.GONE
            addView(aiPanel, LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(portraitSettingsScroll, LinearLayout.LayoutParams(-1, dp(104)))

        photochromButton = smallButton("STYLE • NATURAL") {
            val index = photographicStyles.indexOf(photographicStyle)
            photographicStyle = photographicStyles[(index + 1) % photographicStyles.size]
            photochromEnabled = photographicStyle != "NATURAL"
            photochromButton?.text = "STYLE • $photographicStyle"
            photochromOverlay.visibility = if (photochromEnabled) View.VISIBLE else View.GONE
            startCamera()
        }
        root.addView(photochromButton, LinearLayout.LayoutParams(-1, dp(34)))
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
        val exposureValue = label("Exposure compensation • 0.0 EV")
        proPanel.addView(exposureValue)
        val exposure = SeekBar(this).apply { max = 100; progress = 50 }
        proPanel.addView(exposure)
        exposure.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                val state = camera?.cameraInfo?.exposureState ?: return
                val range = state.exposureCompensationRange
                if (range.lower > range.upper) {
                    exposureValue.text = "Exposure compensation • Not supported by this camera"
                    return
                }
                val index = (range.lower +
                    ((range.upper - range.lower) * progress / 100)).coerceIn(range.lower, range.upper)
                val ev = index * state.exposureCompensationStep.toFloat()
                exposureValue.text = "Exposure compensation • ${if (ev > 0f) "+" else ""}${"%.1f".format(java.util.Locale.US, ev)} EV"
                if (fromUser) camera?.cameraControl?.setExposureCompensationIndex(index)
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
        aiPanel.addView(label("PRO PORTRAIT • DSLR BACKGROUND BLUR"))
        aiPanel.addView(label("Hardware Bokeh is used when supported. Otherwise, on-device person segmentation creates a blurred copy after capture."))
        portraitStatus = label("Portrait mode is checking camera support…")
        aiPanel.addView(portraitStatus)
        aiPanel.addView(label("PRO FOCUS • Tap the subject in preview to focus it; background blur is applied on capture."))
        aiPanel.addView(label("BLUR CONTROL • AUTO or MANUAL"))
        val blurValue = label("Automatic blur • strength selected from detected subject coverage")
        aiPanel.addView(blurValue)
        val blurSlider = SeekBar(this).apply {
            max = 20
            progress = portraitBlurStrength
            isEnabled = !portraitBlurAutomatic
        }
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
                if (!portraitBlurAutomatic) {
                    blurValue.text = "Manual blur strength: $portraitBlurStrength/20 • Aperture look: $portraitApertureLabel"
                }
            }
            override fun onStartTrackingTouch(bar: SeekBar?) {}
            override fun onStopTrackingTouch(bar: SeekBar?) {}
        })
        aiPanel.addView(blurSlider)
        val blurModeButton = smallButton(if (portraitBlurAutomatic) "AUTO BLUR • ON" else "MANUAL BLUR • ON") { }
        aiPanel.addView(blurModeButton)
        blurModeButton.setOnClickListener {
            portraitBlurAutomatic = !portraitBlurAutomatic
            blurModeButton.text = if (portraitBlurAutomatic) "AUTO BLUR • ON" else "MANUAL BLUR • ON"
            blurSlider.isEnabled = !portraitBlurAutomatic
            blurValue.text = if (portraitBlurAutomatic) {
                "Automatic blur • strength selected from detected subject coverage"
            } else {
                "Manual blur strength: $portraitBlurStrength/20 • Aperture look: $portraitApertureLabel"
            }
        }
        portraitToggleButton = smallButton("TURN PORTRAIT ON") {
            portraitEnabled = !portraitEnabled
            if (!portraitEnabled) hardwareBokehBlocked = false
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
        portraitSettingsScroll?.visibility = if (mode == "PORTRAIT") View.VISIBLE else View.GONE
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
                // Keep camera exposure automatic so changing light is compensated by the camera,
                // without applying a brightness filter or altering the saved image afterwards.
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(viewFinder.surfaceProvider)
                }
                val captureBuilder = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(98)
                    .setFlashMode(flashMode)
                // Leave still-capture AE/flash coordination to CameraX. Forcing AE here
                // can conflict with some OEM camera extension capture sessions.
                imageCapture = captureBuilder.build()

                val executor = ContextCompat.getMainExecutor(this)
                val extensionsFuture = ExtensionsManager.getInstanceAsync(this, provider)
                extensionsFuture.addListener({
                    try {
                        val extensions = extensionsFuture.get()
                        val useBokeh = portraitEnabled && !hardwareBokehBlocked &&
                            extensions.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH)
                        hardwarePortraitActive = useBokeh
                        val activeSelector = if (useBokeh) {
                            extensions.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.BOKEH)
                        } else baseSelector

                        imageAnalysis = if (photochromEnabled || (portraitEnabled && !useBokeh) || faceBeautyEnabled) {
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
                                            if (faceBeautyEnabled) {
                                                val frameBitmap = imageProxyToBitmap(image)
                                                if (frameBitmap != null && faceBeautyFrameInFlight.compareAndSet(false, true)) {
                                                    LiveFaceBeautyEngine.process(
                                                        frameBitmap,
                                                        analysisExecutor,
                                                        onSuccess = { processed ->
                                                            frameBitmap.recycle()
                                                            faceBeautyFrameInFlight.set(false)
                                                            runOnUiThread {
                                                                if (!isFinishing && faceBeautyEnabled) {
                                                                    val previous = faceBeautyOverlay.drawable
                                                                    faceBeautyOverlay.setImageBitmap(processed)
                                                                    faceBeautyOverlay.visibility = View.VISIBLE
                                                                    (previous as? android.graphics.drawable.BitmapDrawable)?.bitmap
                                                                        ?.takeIf { it !== processed }?.recycle()
                                                                } else processed.recycle()
                                                            }
                                                        },
                                                        onFailure = {
                                                            frameBitmap.recycle()
                                                            faceBeautyFrameInFlight.set(false)
                                                        }
                                                    )
                                                } else frameBitmap?.recycle()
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
                        faceBeautyOverlay.visibility = if (faceBeautyEnabled) View.VISIBLE else View.GONE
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

    private fun takePhoto(retryWithoutHardwareBokeh: Boolean = true) {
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
                    if (hardwarePortraitActive && retryWithoutHardwareBokeh) {
                        hardwareBokehBlocked = true
                        hardwarePortraitActive = false
                        portraitStatus?.text = "Hardware Bokeh capture unavailable • switching to software portrait"
                        Toast.makeText(this@CameraActivity, "Hardware portrait capture failed. Retrying with software portrait…", Toast.LENGTH_LONG).show()
                        startCamera()
                        mainHandler.postDelayed({ takePhoto(retryWithoutHardwareBokeh = false) }, 1200L)
                    } else {
                        Toast.makeText(this@CameraActivity, "Capture failed (code ${exception.imageCaptureError}): ${exception.message ?: exception.cause?.message ?: exception.javaClass.simpleName}", Toast.LENGTH_LONG).show()
                    }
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
                    automatic = portraitBlurAutomatic,
                    focusX = if (portraitFocusSelected) portraitFocusX else null,
                    focusY = if (portraitFocusSelected) portraitFocusY else null,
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

    private fun cameraControlBackground(): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(22).toFloat()
            setColor(Color.argb(105, 35, 35, 38))
        }

    private fun LinearLayout.childrenTint(color: Int) {
        for (i in 0 until childCount) (getChildAt(i) as? TextView)?.setTextColor(color)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
