package com.ghostdslr.studio

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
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
    private var exposure = 0
    private var contrast = 100
    private var saturation = 100
    private var warmth = 0

    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    original = BitmapFactory.decodeStream(stream)?.copy(Bitmap.Config.ARGB_8888, true)
                }
                if (original == null) error("Unsupported image")
                resetValues()
                render()
                status.text = "Photo loaded • Original preserved"
            } catch (_: Exception) {
                toast("Could not open this photo")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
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
        root.addView(heading)
        root.addView(status)
        root.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(actionButton("Choose photo") { picker.launch("image/*") })
        root.addView(sliderRow("Exposure", -60, 60, 0) { exposure = it; render() })
        root.addView(sliderRow("Contrast", 50, 160, 100) { contrast = it; render() })
        root.addView(sliderRow("Saturation", 0, 180, 100) { saturation = it; render() })
        root.addView(sliderRow("Warmth", -40, 40, 0) { warmth = it; render() })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("Original") { showOriginal() }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(actionButton("Reset") { reset() }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(actionButton("Save") { savePhoto() }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(actions)
        setContentView(root)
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
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(source.width * source.height)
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
        preview.setImageBitmap(result)
    }

    private fun showOriginal() {
        preview.setImageBitmap(original)
        status.text = "Original photo preview"
    }

    private fun reset() {
        resetValues()
        render()
        status.text = "Adjustments reset"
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
        val saved = contentResolver.openOutputStream(uri)?.use {
            edited.compress(Bitmap.CompressFormat.JPEG, 96, it)
        } ?: false
        toast(if (saved) "Saved in Pictures/GhostDSLRStudio" else "Photo save failed")
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
