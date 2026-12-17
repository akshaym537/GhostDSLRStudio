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

class MainActivity : ComponentActivity() {
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private var original: Bitmap? = null
    private var referencePhoto: Bitmap? = null
    private var rendered: Bitmap? = null
    private val sliders = mutableListOf<Pair<SeekBar, Int>>()
    private var transferMode = "STYLE_ONLY"
    private var exposure = 0
    private var contrast = 100
    private var saturation = 100
    private var warmth = 0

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
                status.text = "Photo loaded • Original preserved"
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
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 12, 16, 12)
            setBackgroundColor(Color.rgb(15, 17, 23))
        }
        val heading = TextView(this).apply {
            text = "GHOST DSLR STUDIO"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        }
        status = TextView(this).apply {
            text = "Choose a photo to start editing"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(28, 31, 40))
            contentDescription = "Edited photo preview"
        }
        content.addView(heading)
        content.addView(status)
        content.addView(preview, LinearLayout.LayoutParams(-1, 260))
        content.addView(actionButton("Choose Photo 1 • Person / Source") { picker.launch("image/*") })
        content.addView(actionButton("Choose Photo 2 • Reference") { referencePicker.launch("image/*") })
        val transferHeading = TextView(this).apply {
            text = "TWO-PHOTO REFERENCE TRANSFER"
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(0, 14, 0, 6)
        }
        content.addView(transferHeading)
        val modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            val style = RadioButton(this@MainActivity).apply { text = "Style only (face and pose preserved)"; id = View.generateViewId(); isChecked = true; setTextColor(Color.WHITE) }
            val full = RadioButton(this@MainActivity).apply { text = "Style + pose + background"; id = View.generateViewId(); setTextColor(Color.WHITE) }
            addView(style); addView(full)
            setOnCheckedChangeListener { group, checkedId -> transferMode = if (checkedId == full.id) "STYLE_POSE_BACKGROUND" else "STYLE_ONLY" }
        }
        content.addView(modeGroup)
        val prompt = EditText(this).apply {
            hint = "Optional instruction (e.g. natural DSLR lighting, soft bokeh)"
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(35, 38, 48))
            minLines = 2
        }
        content.addView(prompt)
        content.addView(actionButton("Check Transfer Inputs") {
            when {
                original == null -> toast("Pehle Photo 1 select karein")
                referencePhoto == null -> toast("Photo 2 reference select karein")
                else -> status.text = "Both photos ready • $transferMode • AI model/backend integration is still required; no fake result will be shown."
            }
        })
        content.addView(sliderRow("Exposure", -60, 60, 0) { exposure = it; render() })
        content.addView(sliderRow("Contrast", 50, 160, 100) { contrast = it; render() })
        content.addView(sliderRow("Saturation", 0, 180, 100) { saturation = it; render() })
        content.addView(sliderRow("Warmth", -40, 40, 0) { warmth = it; render() })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("Original") { showOriginal() }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(actionButton("Reset") { reset() }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(actionButton("Save") { savePhoto() }, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(actions)
        val scroll = ScrollView(this).apply { addView(content) }
        setContentView(scroll)
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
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

    private fun adjustedBitmap(): Bitmap? {
        val source = original ?: return null
        val pixelCount = source.width.toLong() * source.height.toLong()
        if (pixelCount > Int.MAX_VALUE) {
            toast("Image is too large to process safely")
            return null
        }
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(pixelCount.toInt())
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        val exp = exposure / 100f
        val cf = contrast / 100f
        val sat = saturation / 100f
        for (i in pixels.indices) {
            val c = pixels[i]
            val luma = 0.213f * Color.red(c) + 0.715f * Color.green(c) + 0.072f * Color.blue(c)
            fun channel(v: Int, offset: Float): Int =
                (((luma + (v - luma) * sat - 128f) * cf) + 128f + exp * 255f + offset).toInt().coerceIn(0, 255)
            pixels[i] = Color.argb(
                Color.alpha(c),
                channel(Color.red(c), warmth.toFloat()),
                channel(Color.green(c), 0f),
                channel(Color.blue(c), -warmth.toFloat())
            )
        }
        output.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        return output
    }

    private fun render() {
        val result = adjustedBitmap() ?: return
        val previous = rendered
        rendered = result
        preview.setImageBitmap(result)
        if (previous !== original && previous !== referencePhoto && previous !== result) previous?.recycle()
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
        val edited = adjustedBitmap() ?: return toast("Choose a photo first")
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
