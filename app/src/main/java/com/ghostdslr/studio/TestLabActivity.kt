package com.ghostdslr.studio

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Build
import android.os.StatFs
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TestLabActivity : ComponentActivity() {
    private lateinit var output: TextView
    private val report = StringBuilder()
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        output.append("\n\nPHOTO SEGMENTATION TEST: RUNNING")
        try {
            val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            if (bitmap == null) {
                addResult("Photo decode", false, "Android could not decode selected image")
                return@registerForActivityResult
            }
            addResult("Photo decode", true, "${bitmap.width} x ${bitmap.height}")
            if (bitmap.width < 256 || bitmap.height < 256) {
                addResult("Person segmentation", false, "Photo must be at least 256 x 256")
                bitmap.recycle()
                return@registerForActivityResult
            }
            SelfieSegmentationEngine.createPersonMask(bitmap,
                onSuccess = { mask ->
                    runOnUiThread {
                        var foreground = 0
                        val sampleX = (mask.width / 100).coerceAtLeast(1)
                        val sampleY = (mask.height / 100).coerceAtLeast(1)
                        val row = IntArray(mask.width)
                        var total = 0
                        var y = 0
                        while (y < mask.height) {
                            mask.getPixels(row, 0, mask.width, 0, y, mask.width, 1)
                            var x = 0
                            while (x < mask.width) {
                                if (android.graphics.Color.alpha(row[x]) > 127) foreground++
                                total++
                                x += sampleX
                            }
                            y += sampleY
                        }
                        addResult("Person segmentation", true,
                            "Mask generated ${mask.width}x${mask.height}; sampled foreground pixels ${foreground}/${total}")
                        mask.recycle()
                        bitmap.recycle()
                    }
                },
                onFailure = { error ->
                    runOnUiThread {
                        addResult("Person segmentation", false, error.message ?: error.javaClass.simpleName)
                        bitmap.recycle()
                    }
                }
            )
        } catch (error: Exception) {
            addResult("Photo segmentation", false, error.message ?: error.javaClass.simpleName)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(android.graphics.Color.rgb(12, 14, 20))
        }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }
        page.addView(TextView(this).apply {
            text = "GHOST AI TEST LAB"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.rgb(238, 190, 92))
        })
        page.addView(TextView(this).apply {
            text = "Run checks on this phone and share the report for debugging."
            textSize = 13f
            setTextColor(android.graphics.Color.LTGRAY)
        })
        page.addView(button("RUN DEVICE DIAGNOSTICS") { runDeviceTests() })
        page.addView(button("ENABLE DAILY AUTO TESTS") { enableDailyTests() })
        page.addView(button("DISABLE DAILY AUTO TESTS") { disableDailyTests() })
        page.addView(TextView(this).apply {
            text = "Auto tests run safe local diagnostics every 24 hours. No photos, camera capture, shell commands, or uploads."
            textSize = 12f
            setTextColor(android.graphics.Color.LTGRAY)
        })
        page.addView(button("TEST AI PERSON SEGMENTATION WITH PHOTO") {
            pickPhoto.launch("image/*")
        })
        page.addView(button("SHARE TEST REPORT") { shareReport() })
        page.addView(button("CLEAR REPORT") {
            report.clear()
            output.text = "No tests run yet."
        })
        output = TextView(this).apply {
            text = "No tests run yet."
            textSize = 12f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 20, 0, 20)
        }
        page.addView(output)
        setContentView(ScrollView(this).apply { addView(page) })
        val saved = getSharedPreferences("test_lab", MODE_PRIVATE).getString("latest_report", null)
        if (!saved.isNullOrBlank()) {
            report.append(saved)
            output.text = saved
        }
        runDeviceTests()
    }

    private fun enableDailyTests() {
        val request = PeriodicWorkRequestBuilder<DailyDiagnosticsWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            DailyDiagnosticsWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        Toast.makeText(this, "Daily auto tests enabled", Toast.LENGTH_LONG).show()
    }

    private fun disableDailyTests() {
        WorkManager.getInstance(this).cancelUniqueWork(DailyDiagnosticsWorker.WORK_NAME)
        Toast.makeText(this, "Daily auto tests disabled", Toast.LENGTH_LONG).show()
    }

    private fun addResult(name: String, passed: Boolean, detail: String) {
        val line = "${if (passed) "PASS" else "FAIL"} | $name | $detail"
        report.append(line).append('\n')
        output.text = report.toString()
    }

    private fun runDeviceTests() {
        report.clear()
        report.append("GHOST DSLR STUDIO TEST REPORT\n")
        report.append("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}\n")
        report.append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\n")
        report.append("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n\n")
        val camera = packageManager.hasSystemFeature("android.hardware.camera.any")
        addResult("Camera hardware", camera, if (camera) "Camera feature available" else "No camera feature reported")
        val memory = (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager)
        val info = android.app.ActivityManager.MemoryInfo()
        memory.getMemoryInfo(info)
        addResult("Available memory", info.availMem > 256L * 1024 * 1024,
            "${info.availMem / (1024 * 1024)} MB available; low-memory=${info.lowMemory}")
        val storage = StatFs(filesDir.absolutePath).availableBytes
        addResult("App storage", storage > 100L * 1024 * 1024,
            "${storage / (1024 * 1024)} MB available")
        addResult("Internet permission", packageManager.checkPermission(
            android.Manifest.permission.INTERNET, packageName) == android.content.pm.PackageManager.PERMISSION_GRANTED,
            "Manifest permission check only; server reachability is not tested")
        addResult("AI segmentation library", try {
            Class.forName("com.google.mlkit.vision.segmentation.Segmentation")
            true
        } catch (_: Exception) { false }, "ML Kit class availability check")
        addResult("Cloud object server", false,
            "NOT TESTED: server URL is not configured/deployed yet; no fake PASS")
    }

    private fun shareReport() {
        val content = report.toString()
        if (content.isBlank()) {
            Toast.makeText(this, "Run tests first", Toast.LENGTH_SHORT).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "GHOST DSLR STUDIO Test Report")
            putExtra(Intent.EXTRA_TEXT, content)
        }
        startActivity(Intent.createChooser(send, "Share test report"))
    }
}
