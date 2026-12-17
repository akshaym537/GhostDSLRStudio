package com.ghostdslr.studio

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.Bundle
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

class CameraActivity : ComponentActivity() {
    private lateinit var viewFinder: PreviewView
    private lateinit var proPanel: LinearLayout
    private lateinit var aiPanel: LinearLayout
    private var imageCapture: ImageCapture? = null
    private var camera: Camera? = null
    private var cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
    private var flashEnabled = false
    private var torchEnabled = false
    private var currentMode = "PHOTO"
    private var portraitStatus: TextView? = null
    private var portraitEnabled = false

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
        header.addView(smallButton("Flash Off") {
            flashEnabled = !flashEnabled
            imageCapture?.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
            Toast.makeText(this, if (flashEnabled) "Capture flash on" else "Capture flash off", Toast.LENGTH_SHORT).show()
        })
        root.addView(header)

        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modes.addView(smallButton("PHOTO") { showMode("PHOTO") }, LinearLayout.LayoutParams(0, dp(44), 1f))
        modes.addView(smallButton("PRO") { showMode("PRO") }, LinearLayout.LayoutParams(0, dp(44), 1f))
        modes.addView(smallButton("PORTRAIT") { showMode("PORTRAIT") }, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(modes)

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
        root.addView(viewFinder, LinearLayout.LayoutParams(-1, 0, 1f))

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
        aiPanel.addView(label("Uses the phone camera's supported Bokeh portrait extension."))
        portraitStatus = label("Portrait mode is checking camera support…")
        aiPanel.addView(portraitStatus)
        aiPanel.addView(smallButton("TURN PORTRAIT OFF") {
            portraitEnabled = false
            startCamera()
        })
    }

    private fun showMode(mode: String) {
        currentMode = mode
        proPanel.visibility = if (mode == "PRO") android.view.View.VISIBLE else android.view.View.GONE
        aiPanel.visibility = if (mode == "PORTRAIT") android.view.View.VISIBLE else android.view.View.GONE
        if (mode == "PORTRAIT") {
            portraitEnabled = true
            portraitStatus?.text = "Checking hardware Bokeh support…"
            startCamera()
        } else if (portraitEnabled) {
            portraitEnabled = false
            startCamera()
        }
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
                    .setFlashMode(if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                    .build()

                val executor = ContextCompat.getMainExecutor(this)
                val extensionsFuture = ExtensionsManager.getInstanceAsync(this, provider)
                extensionsFuture.addListener({
                    try {
                        val extensions = extensionsFuture.get()
                        val useBokeh = portraitEnabled &&
                            baseSelector == CameraSelector.DEFAULT_BACK_CAMERA &&
                            extensions.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH)
                        val activeSelector = if (useBokeh) {
                            extensions.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.BOKEH)
                        } else baseSelector

                        provider.unbindAll()
                        camera = provider.bindToLifecycle(this, activeSelector, preview, imageCapture)
                        camera?.cameraControl?.enableTorch(torchEnabled)

                        if (portraitEnabled) {
                            portraitStatus?.text = if (useBokeh) {
                                "PORTRAIT BOKEH ON • Hardware portrait effect active"
                            } else {
                                "Hardware Bokeh is not available for this camera. Portrait blur is OFF; no fake effect applied."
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
                    Toast.makeText(this@CameraActivity, "Photo saved • Pictures/GhostDSLRStudio", Toast.LENGTH_LONG).show()
                }
                override fun onError(exception: ImageCaptureException) {
                    Toast.makeText(this@CameraActivity, "Capture failed: ${exception.message}", Toast.LENGTH_LONG).show()
                }
            })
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
