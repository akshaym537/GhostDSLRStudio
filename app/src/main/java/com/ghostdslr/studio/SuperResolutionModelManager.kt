package com.ghostdslr.studio

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads the pinned RealESRGAN_x4plus ONNX export into app-private storage.
 *
 * This downloads model weights only. User photos are never sent to this URL.
 * The model is not considered installed until its SHA-256 matches the pin.
 */
object SuperResolutionModelManager {
    const val MODEL_FILE_NAME = "ghost_realesrgan_x4plus.onnx"
    const val MODEL_SIZE_BYTES = 67_051_973L

    // Community-hosted ONNX export of RealESRGAN_x4plus. Verify provenance and
    // redistribution terms before shipping this model in a public app release.
    private const val MODEL_URL = "https://assets.xlab.my/models/RealESRGAN_x4plus.onnx"
    private const val EXPECTED_SHA256 =
        "39d5218cfcef542d667821a0d2072cfa51bfd857ab0e4ae7dc067c399a88d323"

    fun installedModel(context: Context): File? {
        val file = File(context.filesDir, "models/$MODEL_FILE_NAME")
        return file.takeIf { it.isFile && it.length() == MODEL_SIZE_BYTES && sha256(it) == EXPECTED_SHA256 }
    }

    /**
     * Call from a worker thread. Progress is 0..100; result is delivered once.
     * A temporary file is used so interrupted downloads never look installed.
     */
    fun download(
        context: Context,
        onProgress: (Int) -> Unit,
        onComplete: (Result<File>) -> Unit
    ) {
        Thread {
            var connection: HttpURLConnection? = null
            val directory = File(context.filesDir, "models")
            val target = File(directory, MODEL_FILE_NAME)
            val temporary = File(directory, "$MODEL_FILE_NAME.part")
            try {
                if (!directory.exists() && !directory.mkdirs()) {
                    error("Cannot create private model directory")
                }
                installedModel(context)?.let {
                    onProgress(100)
                    onComplete(Result.success(it))
                    return@Thread
                }
                temporary.delete()
                connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "GhostDSLRStudio/0.1")
                    connect()
                }
                check(connection!!.responseCode == HttpURLConnection.HTTP_OK) {
                    "Model server returned HTTP ${connection!!.responseCode}"
                }
                val expectedLength = connection!!.contentLengthLong
                check(expectedLength <= 0L || expectedLength == MODEL_SIZE_BYTES) {
                    "Unexpected model file size"
                }
                connection!!.inputStream.use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(1024 * 256)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            total += count
                            check(total <= MODEL_SIZE_BYTES) { "Model download exceeded expected size" }
                            onProgress(((total * 100L) / MODEL_SIZE_BYTES).toInt().coerceIn(0, 99))
                        }
                        output.fd.sync()
                        check(total == MODEL_SIZE_BYTES) { "Model download was incomplete" }
                    }
                }
                check(sha256(temporary) == EXPECTED_SHA256) {
                    "Model checksum verification failed; downloaded file was rejected"
                }
                if (target.exists() && !target.delete()) error("Cannot replace old model")
                check(temporary.renameTo(target)) { "Cannot install verified model file" }
                onProgress(100)
                onComplete(Result.success(target))
            } catch (error: Throwable) {
                temporary.delete()
                onComplete(Result.failure(error))
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 256)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
}
