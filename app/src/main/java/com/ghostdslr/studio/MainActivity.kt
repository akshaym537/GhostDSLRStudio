package com.ghostdslr.studio

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.BitmapFactory.Options
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.app.AlertDialog
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : ComponentActivity() {
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var frame1Preview: ImageView
    private lateinit var frame2Preview: ImageView
    private var original: Bitmap? = null
    private var referencePhoto: Bitmap? = null
    private var rendered: Bitmap? = null
    private val sliders = mutableListOf<Pair<SeekBar, Int>>()
    private var transferMode = "STYLE_ONLY"
    private var exposure = 0
    private var contrast = 100
    private var saturation = 100
    private var warmth = 0
    private val renderExecutor = Executors.newSingleThreadExecutor()
    private val renderGeneration = AtomicInteger(0)

    private fun decodePhoto(uri: android.net.Uri): Bitmap? {
        val bounds = Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val maxDimension = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDimension / sample > 4096) sample *= 2
        val options = Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val previousOriginal = original
                original = decodePhoto(uri)
                if (previousOriginal !== rendered && previousOriginal !== referencePhoto) previousOriginal?.recycle()
                if (original == null) error("Unsupported image")
                resetValues()
                syncSliders()
                render()
                if (::frame1Preview.isInitialized) frame1Preview.setImageBitmap(original)
                status.text = "Photo 1 loaded • Original preserved"
            } catch (_: Exception) {
                toast("Could not open this photo")
            }
        }
    }

    private val referencePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val previousReference = referencePhoto
                referencePhoto = decodePhoto(uri)
                if (previousReference !== original && previousReference !== rendered) previousReference?.recycle()
                if (referencePhoto == null) error("Unsupported reference image")
                if (::frame2Preview.isInitialized) frame2Preview.setImageBitmap(referencePhoto)
                status.text = "Reference photo loaded • Source photo remains unchanged"
            } catch (_: Exception) {
                toast("Could not open reference photo")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(28))
            setBackgroundColor(Color.rgb(12, 14, 20))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brandMark = ImageView(this).apply {
            setImageResource(R.drawable.ic_ghost_dslr)
            contentDescription = "Ghost DSLR Studio logo"
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        topBar.addView(brandMark, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(10) })
        val brand = TextView(this).apply {
            text = "GHOST DSLR STUDIO"
            textSize = 16f
            maxLines = 1
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val version = TextView(this).apply {
            text = "AI MODEL PENDING"
            textSize = 10f
            setTextColor(Color.rgb(170, 178, 196))
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(31, 54, 76))
                cornerRadius = dp(18).toFloat()
            }
        }
        topBar.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(topBar)
        page.addView(TextView(this).apply {
            text = "Your mobile photo studio"
            textSize = 13f
            setTextColor(Color.rgb(166, 174, 190))
            setPadding(0, dp(4), 0, dp(16))
        })

        val primaryActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun homeFrame(title: String, subtitle: String, button: View): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(9), dp(12), dp(9), dp(12))
                background = panelBackground()
                addView(TextView(this@MainActivity).apply {
                    text = title
                    textSize = 13f
                    gravity = Gravity.CENTER
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setTextColor(Color.rgb(238, 190, 92))
                })
                addView(TextView(this@MainActivity).apply {
                    text = subtitle
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(Color.rgb(181, 190, 207))
                    setPadding(0, dp(3), 0, dp(8))
                })
                addView(button, LinearLayout.LayoutParams(-1, dp(76)))
            }
        }
        val cameraFrame = homeFrame("CAMERA", "Capture photos and video",
            actionButton("📷  OPEN CAMERA") {
                startActivity(android.content.Intent(this, CameraActivity::class.java))
            }.apply { textSize = 13f; isAllCaps = false })
        val editingFrame = homeFrame("EDITING", "Edit your selected photo",
            actionButton("✏️  OPEN EDITOR") {
                picker.launch("image/*")
            }.apply { textSize = 13f; isAllCaps = false })
        primaryActions.addView(cameraFrame, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        primaryActions.addView(editingFrame, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        page.addView(primaryActions)

        val aiFrame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(10))
            background = panelBackground()
        }
        aiFrame.addView(sectionHeading("AI TOOLS", "Har tool ka alag button"))
        val aiToolsGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun addAiToolRow(first: Pair<String, () -> Unit>, second: Pair<String, () -> Unit>) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            listOf(first, second).forEach { (label, action) ->
                row.addView(actionButton(label, action).apply {
                    textSize = 12f
                    isAllCaps = false
                    minHeight = dp(64)
                }, LinearLayout.LayoutParams(0, dp(70), 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                })
            }
            aiToolsGrid.addView(row)
        }

        fun addAiToolSingle(label: String, action: () -> Unit) {
            aiToolsGrid.addView(actionButton(label, action).apply {
                textSize = 12f
                isAllCaps = false
                minHeight = dp(64)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(70)
            ).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }
        addAiToolRow("🌈  PHOTOCHROM" to {
            val source = original
            if (source == null) {
                picker.launch("image/*")
                toast("Pehle photo select karein, phir Photochrom apply karein")
            } else {
                try {
                    val result = photochromBitmap(source)
                    val previous = rendered
                    rendered = result
                    preview.setImageBitmap(result)
                    if (previous !== original && previous !== referencePhoto && previous !== result) previous?.recycle()
                    status.text = "Photochrom false-colour effect applied • Original preserved • Not real infrared capture"
                } catch (error: OutOfMemoryError) {
                    toast("Photo bahut badi hai. Chhoti image try karein.")
                } catch (error: Exception) {
                    toast("Photochrom failed: ${error.message ?: "processing error"}")
                }
            }
        }, "✨  AUTO COLOUR" to {
            val source = original
            if (source == null) {
                picker.launch("image/*")
                toast("Photo select karne ke baad Auto Colour dabayein")
            } else {
                try {
                    val result = autoColourBitmap(source)
                    val previous = rendered
                    rendered = result
                    preview.setImageBitmap(result)
                    if (previous !== original && previous !== referencePhoto && previous !== result) previous?.recycle()
                    status.text = "Auto Colour applied • Original preserved"
                } catch (error: OutOfMemoryError) {
                    toast("Photo bahut badi hai. Chhoti image try karein.")
                } catch (error: Exception) {
                    toast("Auto Colour failed: ${error.message ?: "processing error"}")
                }
            }
        })
        addAiToolSingle("🪄  AI PROMPT EDIT") {
            picker.launch("image/*")
            toast("Photo select karke neeche AI Photo Edit prompt use karein")
        }
        addAiToolRow("🧍  PORTRAIT BLUR" to {
            val source = original
            if (source == null) {
                picker.launch("image/*")
                toast("Pehle portrait photo select karein")
            } else {
                status.text = "AI portrait depth map running on this phone…"
                SelfieSegmentationEngine.createPortraitBlur(
                    source,
                    onSuccess = { result ->
                        runOnUiThread {
                            if (isFinishing || isDestroyed) {
                                result.recycle()
                                return@runOnUiThread
                            }
                            val previous = rendered
                            rendered = result
                            preview.setImageBitmap(result)
                            if (previous !== original && previous !== referencePhoto && previous !== result) previous?.recycle()
                            status.text = "Portrait blur applied • Person kept sharp • Original photo preserved"
                        }
                    },
                    onFailure = { error ->
                        runOnUiThread {
                            status.text = "Portrait blur failed"
                            toast("Portrait processing failed: ${error.message ?: "unknown error"}")
                        }
                    }
                )
            }
        }, "🔍  4X SUPER ZOOM" to {
            toast("4X model download aur inference status neeche Super Zoom section mein hai")
        })
        addAiToolRow("🧠  AI PERSON MASK" to {
            val source = original
            if (source == null) {
                picker.launch("image/*")
                toast("Pehle person wali photo select karein")
            } else {
                status.text = "AI person segmentation running on this phone…"
                SelfieSegmentationEngine.createPersonMask(
                    source,
                    onSuccess = { mask ->
                        val previous = rendered
                        rendered = mask
                        preview.setImageBitmap(mask)
                        if (previous !== original && previous !== referencePhoto && previous !== mask) previous?.recycle()
                        status.text = "AI person mask ready • White = detected person • Transparent = background"
                    },
                    onFailure = { error ->
                        status.text = "AI segmentation failed"
                        toast("AI detection failed: ${error.message ?: "unknown error"}")
                    }
                )
            }
        }, "🧪  AI MODEL STATUS" to {
            toast("ML Kit on-device person segmentation is bundled. Choose a photo and run AI PERSON MASK.")
        })
        addAiToolRow("🌄  BACKGROUND AI" to {
            toast("Background replacement ke liye generative AI model abhi integrate nahi hua")
        }, "🧥  POSE / OUTFIT AI" to {
            toast("Pose aur outfit transfer ke liye generative AI model abhi integrate nahi hua")
        })
        addAiToolRow("🎨  REFERENCE MATCH" to {
            if (original == null) picker.launch("image/*") else referencePicker.launch("image/*")
            toast("Photo 1 aur reference photo select karein")
        }, "✨  AI PHOTO CREATE" to {
            toast("On-device image generation model abhi integrate nahi hua")
        })
        addAiToolSingle("🧪  OPEN GHOST AI TEST LAB") {
            startActivity(android.content.Intent(this, TestLabActivity::class.java))
        }
        aiFrame.addView(aiToolsGrid)
        page.addView(aiFrame)

        page.addView(sectionHeading("TWO PHOTO FRAMES", "Photo 1 is your person • Photo 2 is your reference"))
        val frames = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun frameCard(title: String, isFirst: Boolean): LinearLayout {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
                background = panelBackground()
            }
            card.addView(TextView(this).apply {
                text = title
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.rgb(22, 26, 35))
                contentDescription = title
            }
            if (isFirst) frame1Preview = image else frame2Preview = image
            card.addView(image, LinearLayout.LayoutParams(-1, dp(150)))
            card.addView(actionButton(if (isFirst) "Choose Photo 1" else "Choose Photo 2") {
                if (isFirst) picker.launch("image/*") else referencePicker.launch("image/*")
            }.apply { textSize = 11f; isAllCaps = false })
            return card
        }
        frames.addView(frameCard("FRAME 1 • PERSON", true), LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        frames.addView(frameCard("FRAME 2 • REFERENCE", false), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        page.addView(frames)

        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = panelBackground()
        }
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(22, 26, 35))
            contentDescription = "Edited photo preview"
        }
        previewCard.addView(preview, LinearLayout.LayoutParams(-1, dp(210)))
        status = TextView(this).apply {
            text = "No photo selected yet"
            textSize = 12f
            setTextColor(Color.rgb(181, 190, 207))
            setPadding(dp(4), dp(10), dp(4), dp(4))
        }
        previewCard.addView(status)
        page.addView(previewCard)

        page.addView(sectionHeading("AI PHOTO EDIT", "Upload a photo and describe the changes"))
        val aiPrompt = EditText(this).apply {
            hint = "Describe your edit... e.g. Make this look like a natural DSLR portrait, soft background blur, balanced colours. Keep my face unchanged."
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackground(panelBackground())
            minLines = 3
            gravity = Gravity.TOP
        }
        page.addView(aiPrompt, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        page.addView(actionButton("＋  Add photo for AI edit") { picker.launch("image/*") }.apply {
            isAllCaps = false
            textSize = 14f
        })
        page.addView(actionButton("  Generate edited photo") {
            when {
                original == null -> toast("Pehle photo upload karein")
                aiPrompt.text.toString().trim().isEmpty() -> toast("Photo edit ke liye instruction likhein")
                else -> toast("Prompt ready hai. On-device AI model abhi integrate nahi hua hai.")
            }
        }.apply {
            isAllCaps = false
            textSize = 14f
        })
        page.addView(actionButton("  Download Ghost Super Zoom 4X model") {
            val model = SuperResolutionModelManager.installedModel(this)
            if (model != null) {
                AlertDialog.Builder(this)
                    .setTitle("Super Zoom model ready")
                    .setMessage("Verified model file is installed. Image inference is not connected yet.")
                    .setPositiveButton("OK", null)
                    .show()
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Download Super Zoom model?")
                    .setMessage("Downloads about 64 MB of model weights to private app storage. This installs the model only; photo enhancement/inference is a separate step. Download only on Wi-Fi if preferred.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Download") { _, _ ->
                        val progress = android.app.ProgressDialog(this).apply {
                            setTitle("Downloading Ghost Super Zoom")
                            setMessage("Verifying model file…")
                            setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL)
                            max = 100
                            setCancelable(false)
                            show()
                        }
                        SuperResolutionModelManager.download(
                            this,
                            onProgress = { value -> runOnUiThread { progress.progress = value } },
                            onComplete = { result ->
                                runOnUiThread {
                                    progress.dismiss()
                                    result.onSuccess {
                                        AlertDialog.Builder(this)
                                            .setTitle("Model verified")
                                            .setMessage("The 4X model weights are safely installed and SHA-256 verified. Actual image enhancement is not connected yet.")
                                            .setPositiveButton("OK", null)
                                            .show()
                                    }.onFailure { error ->
                                        AlertDialog.Builder(this)
                                            .setTitle("Model download failed")
                                            .setMessage(error.message ?: "Unknown download error")
                                            .setPositiveButton("OK", null)
                                            .show()
                                    }
                                }
                            }
                        )
                    }
                    .show()
            }
        }.apply { isAllCaps = false; textSize = 14f })
        page.addView(actionButton("  Check on-device AI readiness") {
            val activityManager = getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val memoryInfo = android.app.ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            val availableGb = memoryInfo.availMem / (1024.0 * 1024.0 * 1024.0)
            val totalGb = memoryInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            val storage = android.os.StatFs(filesDir.absolutePath)
            val freeStorageGb = storage.availableBytes / (1024.0 * 1024.0 * 1024.0)
            val runtimeMaxGb = Runtime.getRuntime().maxMemory() / (1024.0 * 1024.0 * 1024.0)
            AlertDialog.Builder(this)
                .setTitle("On-device AI readiness")
                .setMessage(
                    "Available system RAM: %.2f GB\\nTotal system RAM: %.2f GB\\nApp Java heap limit: %.2f GB\\nFree app storage volume: %.1f GB\\n\\nThis is a diagnostic only. It does not load the AI model or guarantee that a large generative model will fit.".format(
                        availableGb, totalGb, runtimeMaxGb, freeStorageGb
                    )
                )
                .setPositiveButton("OK", null)
                .show()
        }.apply { isAllCaps = false; textSize = 14f })
        page.addView(TextView(this).apply {
            text = "Flow: Upload photo → Write what to change → Generate → Preview result → Save"
            textSize = 12f
            setTextColor(Color.rgb(166, 174, 190))
            setPadding(dp(4), dp(6), dp(4), dp(4))
        })

        page.addView(sectionHeading("PHOTO TOOLS", "Start with a photo"))
        page.addView(actionButton("  Open Photo Editor  •  Choose Photo") { picker.launch("image/*") }.apply {
            textSize = 14f
            isAllCaps = false
        })
        page.addView(actionButton("  Two-Photo Reference Transfer") {
            if (original == null) picker.launch("image/*") else referencePicker.launch("image/*")
            toast("Select Photo 1 first, then choose the reference photo")
        }.apply { textSize = 14f; isAllCaps = false })
        page.addView(actionButton("  AI Photo Create  •  Coming soon") {
            toast("On-device AI image generation model abhi integrate nahi hua hai")
        }.apply { textSize = 14f; isAllCaps = false })

        page.addView(sectionHeading("REFERENCE TRANSFER", "Copy the reference look while protecting identity"))
        page.addView(TextView(this).apply {
            text = "Current tool: reference colour + lighting only. Pose, background and clothing transfer need a separate generative model."
            textSize = 12f
            setTextColor(Color.rgb(190, 210, 232))
            setPadding(dp(4), dp(6), dp(4), dp(8))
        })
        val identityLock = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            val locked = RadioButton(this@MainActivity).apply {
                text = "Face aur body bilkul same (identity lock)"
                id = View.generateViewId()
                isChecked = true
                setTextColor(Color.WHITE)
            }
            addView(locked)
        }
        page.addView(identityLock)
        val prompt = EditText(this).apply {
            hint = "Optional: describe the exact reference look..."
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.rgb(31, 36, 48))
            minLines = 2
        }
        page.addView(prompt)
        page.addView(actionButton("Validate Reference Photos") {
            when {
                original == null -> toast("Pehle Photo 1 select karein")
                referencePhoto == null -> toast("Photo 2 reference select karein")
                else -> status.text = "Both photos ready • Identity lock ON • Colour + lighting match available. Pose/background/clothing transfer is not active yet."
            }
        })
        page.addView(actionButton("Apply Reference Lighting + Colour") {
            if (original == null || referencePhoto == null) {
                toast("Pehle Photo 1 aur Photo 2 select karein")
            } else {
                applyReferenceLook()
            }
        }.apply { isAllCaps = false })
        page.addView(TextView(this).apply {
            text = "Identity lock keeps the source pixels and body shape intact. Background, pose, camera-angle and clothing replacement require a generative AI model; they are not falsely simulated."
            textSize = 11f
            setTextColor(Color.rgb(166, 174, 190))
            setPadding(dp(4), dp(6), dp(4), dp(8))
        })

        page.addView(sectionHeading("AUTO ENHANCE", "One tap automatic photo correction"))
        page.addView(actionButton("✨  AUTO COLOUR") {
            val source = original
            if (source == null) {
                toast("Pehle photo select karein")
            } else {
                try {
                    val result = autoColourBitmap(source)
                    val previous = rendered
                    rendered = result
                    preview.setImageBitmap(result)
                    if (previous !== original && previous !== referencePhoto && previous !== result) previous?.recycle()
                    status.text = "Auto Colour applied • Exposure, contrast and colour balance adjusted • Original preserved"
                } catch (error: OutOfMemoryError) {
                    toast("Photo bahut badi hai. Chhoti image try karein.")
                } catch (error: Exception) {
                    toast("Auto Colour failed: ${error.message ?: "processing error"}")
                }
            }
        }.apply { isAllCaps = false; textSize = 14f })
        page.addView(actionButton("↺  BACK TO MANUAL ADJUSTMENTS") {
            reset()
        }.apply { isAllCaps = false; textSize = 13f })

        page.addView(sectionHeading("MANUAL EDITING", "Fine-tune your photo"))
        page.addView(sliderRow("Exposure", -60, 60, 0) { exposure = it; render() })
        page.addView(sliderRow("Contrast", 50, 160, 100) { contrast = it; render() })
        page.addView(sliderRow("Saturation", 0, 180, 100) { saturation = it; render() })
        page.addView(sliderRow("Warmth", -40, 40, 0) { warmth = it; render() })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        actions.addView(actionButton("Original") { showOriginal() }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(actionButton("Reset") { reset() }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(actionButton("Save Photo") { savePhoto() }, LinearLayout.LayoutParams(0, -2, 1.2f))
        page.addView(actions)
        page.addView(TextView(this).apply {
            text = "GHOST DSLR STUDIO  •  Original photo is never overwritten"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(123, 132, 150))
            setPadding(0, dp(20), 0, dp(6))
        })

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(page)
        })
    }

    private fun dashboardTile(symbol: String, label: String, action: () -> Unit): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(23, 34, 49), Color.rgb(8, 14, 23))
            ).apply {
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.rgb(0, 160, 230))
            }
            addView(TextView(this@MainActivity).apply {
                text = symbol
                textSize = 25f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(0, 205, 255))
            })
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 10f
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(2), dp(4), dp(2), 0)
            })
            setOnClickListener { action() }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun panelBackground() = android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(20, 31, 46), Color.rgb(7, 13, 22))
    ).apply {
        cornerRadius = dp(16).toFloat()
        setStroke(dp(1), Color.rgb(212, 160, 55))
    }

    private fun sectionHeading(title: String, subtitle: String): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(20), 0, dp(8))
        }
        wrap.addView(TextView(this).apply {
            text = title
            textSize = 10f
            letterSpacing = 0.14f
            setTextColor(Color.rgb(238, 190, 92))
        })
        wrap.addView(TextView(this).apply {
            text = subtitle
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(3), 0, 0)
        })
        return wrap
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.rgb(135, 91, 24), Color.rgb(45, 32, 15))
        ).apply {
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), Color.rgb(238, 190, 92))
        }
        setOnClickListener { action() }
    }

    private fun sliderRow(label: String, minValue: Int, maxValue: Int, initial: Int, onChange: (Int) -> Unit): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply { text = "$label: $initial"; setTextColor(Color.WHITE) }
        val seek = SeekBar(this).apply {
            max = maxValue - minValue
            sliders.add(this to minValue)
            progress = initial - minValue
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = progress + minValue
                    title.text = "$label: $value"
                    if (fromUser) onChange(value)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        wrap.addView(title)
        wrap.addView(seek)
        return wrap
    }

    // Matches global colour and luminance statistics from the reference photo.
    // It deliberately does not alter facial geometry, body shape, pose or clothing.
    private fun applyReferenceLook() {
        val source = original ?: return
        val reference = referencePhoto ?: return
        fun channelStats(bitmap: Bitmap): Pair<DoubleArray, DoubleArray> {
            val step = maxOf(1, maxOf(bitmap.width, bitmap.height) / 256)
            val sums = DoubleArray(3)
            val squares = DoubleArray(3)
            var count = 0
            var y = 0
            while (y < bitmap.height) {
                var x = 0
                while (x < bitmap.width) {
                    val pixel = bitmap.getPixel(x, y)
                    val values = doubleArrayOf(Color.red(pixel).toDouble(), Color.green(pixel).toDouble(), Color.blue(pixel).toDouble())
                    for (i in 0..2) {
                        sums[i] += values[i]
                        squares[i] += values[i] * values[i]
                    }
                    count++
                    x += step
                }
                y += step
            }
            val means = DoubleArray(3) { sums[it] / count.coerceAtLeast(1) }
            val deviations = DoubleArray(3) {
                kotlin.math.sqrt((squares[it] / count.coerceAtLeast(1) - means[it] * means[it]).coerceAtLeast(1.0))
            }
            return means to deviations
        }
        val (sourceMean, sourceStd) = channelStats(source)
        val (referenceMean, referenceStd) = channelStats(reference)
        val count = source.width.toLong() * source.height.toLong()
        if (count > Int.MAX_VALUE) return toast("Image is too large to process safely")
        val input = IntArray(count.toInt())
        source.getPixels(input, 0, source.width, 0, 0, source.width, source.height)
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        for (index in input.indices) {
            val pixel = input[index]
            val old = intArrayOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            val mapped = IntArray(3) { channel ->
                val normalized = (old[channel] - sourceMean[channel]) / sourceStd[channel]
                (referenceMean[channel] + normalized * referenceStd[channel] * 0.85)
                    .toInt().coerceIn(0, 255)
            }
            input[index] = Color.argb(Color.alpha(pixel), mapped[0], mapped[1], mapped[2])
        }
        output.setPixels(input, 0, source.width, 0, 0, source.width, source.height)
        val previous = rendered
        rendered = output
        preview.setImageBitmap(output)
        if (previous !== original && previous !== referencePhoto && previous !== output) previous?.recycle()
        status.text = "Reference colour + lighting matched • Original face/body geometry preserved • Pose/background/clothing unchanged (generative model pending)"
    }

    // Photochrom-inspired false-colour grade. A normal RGB sensor cannot recover NIR data;
    // green-channel weighting is only a visual proxy, not vegetation/NIR detection.
    private fun photochromBitmap(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        require(width > 0 && height > 0) { "Invalid image dimensions" }
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val inputRow = IntArray(width)
        val outputRow = IntArray(width)
        val strength = 0.78
        for (y in 0 until height) {
            source.getPixels(inputRow, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                val pixel = inputRow[x]
                val r0 = Color.red(pixel).toDouble()
                val g0 = Color.green(pixel).toDouble()
                val b0 = Color.blue(pixel).toDouble()
                val luma = (0.2126 * r0 + 0.7152 * g0 + 0.0722 * b0) / 255.0
                val greenProxy = ((g0 - (r0 + b0) * 0.5) / 150.0).coerceIn(0.0, 1.0)
                val blueProxy = ((b0 - r0) / 255.0).coerceIn(0.0, 1.0)
                val contrast = ((luma - 0.42) * 1.18 + 0.42).coerceIn(0.0, 1.0)
                val shadow = 1.0 - contrast
                val highlight = contrast * contrast
                val irR = (20.0 + 185.0 * highlight + 42.0 * greenProxy).coerceIn(0.0, 255.0)
                val irG = (24.0 + 172.0 * contrast + 20.0 * greenProxy).coerceIn(0.0, 255.0)
                val irB = (48.0 + 150.0 * shadow + 58.0 * greenProxy + 20.0 * blueProxy).coerceIn(0.0, 255.0)
                val outR = (r0 * (1.0 - strength) + irR * strength).toInt().coerceIn(0, 255)
                val outG = (g0 * (1.0 - strength) + irG * strength).toInt().coerceIn(0, 255)
                val outB = (b0 * (1.0 - strength) + irB * strength).toInt().coerceIn(0, 255)
                outputRow[x] = Color.argb(Color.alpha(pixel), outR, outG, outB)
            }
            output.setPixels(outputRow, 0, width, 0, y, width, 1)
        }
        return output
    }

    private fun autoColourBitmap(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        require(width > 0 && height > 0) { "Invalid image dimensions" }

        val histogram = IntArray(256)
        val channelSums = DoubleArray(3)
        val sampleStep = maxOf(1, maxOf(width, height) / 1200)
        val row = IntArray(width)
        var samples = 0

        var y = 0
        while (y < height) {
            source.getPixels(row, 0, width, 0, y, width, 1)
            var x = 0
            while (x < width) {
                val c = row[x]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val luminance = ((0.2126 * r) + (0.7152 * g) + (0.0722 * b))
                    .toInt().coerceIn(0, 255)
                histogram[luminance]++
                channelSums[0] += r
                channelSums[1] += g
                channelSums[2] += b
                samples++
                x += sampleStep
            }
            y += sampleStep
        }

        fun percentile(target: Double): Int {
            val wanted = (samples * target).toInt().coerceAtLeast(1)
            var cumulative = 0
            for (value in histogram.indices) {
                cumulative += histogram[value]
                if (cumulative >= wanted) return value
            }
            return 255
        }

        val low = percentile(0.02)
        val high = percentile(0.98).coerceAtLeast(low + 1)
        val means = DoubleArray(3) { channelSums[it] / samples.coerceAtLeast(1) }
        val neutral = means.average()
        val gains = DoubleArray(3) { channel ->
            (neutral / means[channel].coerceAtLeast(1.0)).coerceIn(0.92, 1.08)
        }

        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val outputRow = IntArray(width)
        for (line in 0 until height) {
            source.getPixels(row, 0, width, 0, line, width, 1)
            for (x in 0 until width) {
                val c = row[x]
                fun map(value: Int, gain: Double): Int {
                    val stretched = ((value - low).toDouble() * 255.0 / (high - low))
                        .coerceIn(0.0, 255.0)
                    val normalized = stretched / 255.0
                    val curve = (normalized * normalized * (3.0 - 2.0 * normalized) * 0.12 +
                        normalized * 0.88) * 255.0
                    return (curve * gain).toInt().coerceIn(0, 255)
                }
                outputRow[x] = Color.argb(
                    Color.alpha(c),
                    map(Color.red(c), gains[0]),
                    map(Color.green(c), gains[1]),
                    map(Color.blue(c), gains[2])
                )
            }
            output.setPixels(outputRow, 0, width, 0, line, width, 1)
        }
        return output
    }

    private fun adjustedBitmap(
        source: Bitmap,
        exposureValue: Int,
        contrastValue: Int,
        saturationValue: Int,
        warmthValue: Int
    ): Bitmap? {
        val pixelCount = source.width.toLong() * source.height.toLong()
        if (pixelCount > Int.MAX_VALUE) {
            toast("Image is too large to process safely")
            return null
        }
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(pixelCount.toInt())
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        val exp = exposureValue / 100f
        val cf = contrastValue / 100f
        val sat = saturationValue / 100f
        for (i in pixels.indices) {
            val c = pixels[i]
            val luma = 0.213f * Color.red(c) + 0.715f * Color.green(c) + 0.072f * Color.blue(c)
            fun channel(v: Int, offset: Float): Int =
                (((luma + (v - luma) * sat - 128f) * cf) + 128f + exp * 255f + offset).toInt().coerceIn(0, 255)
            pixels[i] = Color.argb(
                Color.alpha(c),
                channel(Color.red(c), warmthValue.toFloat()),
                channel(Color.green(c), 0f),
                channel(Color.blue(c), -warmthValue.toFloat())
            )
        }
        output.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        return output
    }

    private fun render() {
        val generation = renderGeneration.incrementAndGet()
        val source = original ?: return
        val exp = exposure
        val cont = contrast
        val sat = saturation
        val warm = warmth
        renderExecutor.execute {
            val result = try {
                adjustedBitmap(source, exp, cont, sat, warm)
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || generation != renderGeneration.get()) {
                    result?.recycle()
                    return@runOnUiThread
                }
                if (result == null) {
                    toast("Fine Tune preview failed. Try a smaller photo.")
                    return@runOnUiThread
                }
                val previous = rendered
                rendered = result
                preview.setImageBitmap(result)
                if (previous !== original && previous !== referencePhoto && previous !== result) previous?.recycle()
            }
        }
    }

    private fun showOriginal() {
        val previous = rendered
        rendered = null
        preview.setImageBitmap(original)
        if (previous !== original && previous !== referencePhoto) previous?.recycle()
        status.text = "Original photo preview"
    }

    private fun reset() {
        resetValues()
        syncSliders()
        render()
        status.text = "Adjustments reset"
    }

    private fun syncSliders() {
        sliders.forEach { (seek, minValue) ->
            val value = when (minValue) {
                -60 -> exposure
                50 -> contrast
                0 -> saturation
                -40 -> warmth
                else -> minValue
            }
            seek.progress = value - minValue
        }
    }

    private fun resetValues() {
        exposure = 0
        contrast = 100
        saturation = 100
        warmth = 0
    }

    private fun savePhoto() {
        val previewBitmap = rendered ?: return toast("Fine Tune preview is still processing. Please wait.")
        val edited = previewBitmap.copy(Bitmap.Config.ARGB_8888, false)
            ?: return toast("Could not prepare edited photo. Please try again.")
        val image = ImageView(this).apply {
            setImageBitmap(edited)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(12, 14, 20))
            adjustViewBounds = true
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Preview edited photo")
            .setView(image)
            .setNegativeButton("Back to edit") { _, _ -> edited.recycle() }
            .setPositiveButton("Save photo") { _, _ -> saveBitmap(edited) }
            .setOnCancelListener { edited.recycle() }
            .create()
        dialog.setOnDismissListener { image.setImageDrawable(null) }
        dialog.show()
    }

    private fun saveBitmap(edited: Bitmap) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "GhostDSLR_" + System.currentTimeMillis() + ".jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/GhostDSLRStudio")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return toast("Could not create output file")
        val saved = try {
            contentResolver.openOutputStream(uri)?.use {
                edited.compress(Bitmap.CompressFormat.JPEG, 96, it)
            } ?: false
        } catch (_: Exception) {
            false
        }
        if (!saved) contentResolver.delete(uri, null, null)
        edited.recycle()
        toast(if (saved) "Saved in Pictures/GhostDSLRStudio" else "Photo save failed")
    }

    override fun onDestroy() {
        renderGeneration.incrementAndGet()
        renderExecutor.shutdownNow()
        preview.setImageDrawable(null)
        rendered?.takeIf { it !== original && it !== referencePhoto }?.recycle()
        original?.recycle()
        referencePhoto?.recycle()
        rendered = null
        original = null
        referencePhoto = null
        super.onDestroy()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
