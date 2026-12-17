package com.ghostdslr.studio

import android.content.Context
import android.os.Build
import android.os.StatFs
import android.app.ActivityManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Safe unattended diagnostics only. It never opens the camera, reads user photos,
 * executes shell commands, or uploads device information.
 */
class DailyDiagnosticsWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        return try {
            val lines = StringBuilder()
            lines.append("GHOST DSLR STUDIO AUTO TEST REPORT\\n")
            lines.append("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}\\n")
            lines.append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\\n")
            lines.append("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\\n")
            val camera = applicationContext.packageManager.hasSystemFeature("android.hardware.camera.any")
            lines.append("${if (camera) "PASS" else "FAIL"} | Camera hardware | Feature available=$camera\\n")
            val manager = applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memory = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(memory)
            lines.append("${if (memory.availMem > 256L * 1024 * 1024) "PASS" else "FAIL"} | Available memory | ${memory.availMem / (1024 * 1024)} MB; low-memory=${memory.lowMemory}\\n")
            val storage = StatFs(applicationContext.filesDir.absolutePath).availableBytes
            lines.append("${if (storage > 100L * 1024 * 1024) "PASS" else "FAIL"} | App storage | ${storage / (1024 * 1024)} MB\\n")
            val internet = applicationContext.packageManager.checkPermission(
                android.Manifest.permission.INTERNET, applicationContext.packageName
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            lines.append("${if (internet) "PASS" else "FAIL"} | Internet permission | Manifest only; no network request\\n")
            val segmentation = try {
                Class.forName("com.google.mlkit.vision.segmentation.Segmentation")
                true
            } catch (_: Exception) { false }
            lines.append("${if (segmentation) "PASS" else "FAIL"} | AI segmentation library | Class availability only\\n")
            lines.append("NOT TESTED | Cloud server | No server URL configured\\n")
            lines.append("NOTE | Scope | Local diagnostics only; no camera/photo access and no upload.\\n")
            applicationContext.getSharedPreferences("test_lab", Context.MODE_PRIVATE)
                .edit().putString("latest_report", lines.toString()).putLong("last_auto_test", System.currentTimeMillis()).apply()
            Result.success()
        } catch (error: Exception) {
            Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "ghost_dslr_daily_test"
    }
}
