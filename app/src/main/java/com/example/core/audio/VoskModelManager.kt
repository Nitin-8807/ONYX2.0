package com.example.core.audio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

enum class VoskModelLang(
    val label: String,
    val sizeLabel: String,
    val downloadUrl: String,
    val folderName: String,
) {
    EN_IN(
        label = "Indian EN",
        sizeLabel = "~36 MB",
        downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip",
        folderName = "vosk-model-small-en-in-0.4",
    ),
    EN_US(
        label = "English",
        sizeLabel = "~40 MB",
        downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
        folderName = "vosk-model-small-en-us-0.15",
    ),
    HI(
        label = "Hindi",
        sizeLabel = "~42 MB",
        downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
        folderName = "vosk-model-small-hi-0.22",
    );

    companion object {
        fun fromStored(value: String?): VoskModelLang {
            return entries.firstOrNull { it.name == value } ?: EN_US
        }
    }
}

/**
 * Manages downloading, verifying, extracting, and removing official small Vosk
 * speech models inside app-private storage (no broad storage permissions required).
 */
object VoskModelManager {
    private const val MODEL_DIR_NAME = "vosk_model"
    private const val LANG_MARKER_NAME = "vosk_model_lang.txt"
    private const val TEMP_ZIP_NAME = "vosk_download_tmp.zip"
    private const val TEMP_EXTRACT_DIR_NAME = "vosk_extract_tmp"
    private const val OLD_MODEL_DIR_NAME = "vosk_model_old"

    private const val MAX_REDIRECTS = 5
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_COMPRESSED_BYTES = 120L * 1024L * 1024L
    private const val MAX_UNCOMPRESSED_BYTES = 260L * 1024L * 1024L
    private const val MAX_ZIP_ENTRIES = 2_000

    private val ALLOWED_HOSTS = setOf("alphacephei.com", "www.alphacephei.com")

    fun isModelInstalled(context: Context): Boolean = getInstalledModelDir(context) != null

    fun getInstalledModelDir(context: Context): File? {
        val dir = File(context.filesDir, MODEL_DIR_NAME)
        return if (isValidVoskModelRoot(dir)) dir else null
    }

    fun getInstalledLang(context: Context): VoskModelLang? {
        if (!isModelInstalled(context)) return null
        val marker = File(context.filesDir, LANG_MARKER_NAME)
        if (!marker.exists()) return VoskModelLang.EN_US
        return runCatching {
            VoskModelLang.fromStored(marker.readText().trim())
        }.getOrDefault(VoskModelLang.EN_US)
    }

    fun deleteModel(context: Context) {
        runCatching { File(context.filesDir, MODEL_DIR_NAME).deleteRecursively() }
        runCatching { File(context.filesDir, OLD_MODEL_DIR_NAME).deleteRecursively() }
        runCatching { File(context.filesDir, LANG_MARKER_NAME).delete() }
        runCatching { File(context.filesDir, TEMP_ZIP_NAME).delete() }
        runCatching { File(context.filesDir, TEMP_EXTRACT_DIR_NAME).deleteRecursively() }
    }

    suspend fun downloadAndExtract(
        context: Context,
        lang: VoskModelLang,
        onProgress: (Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val appFiles = context.filesDir
        val tempZip = File(appFiles, TEMP_ZIP_NAME)
        val tempExtractDir = File(appFiles, TEMP_EXTRACT_DIR_NAME)
        val targetDir = File(appFiles, MODEL_DIR_NAME)
        val oldDir = File(appFiles, OLD_MODEL_DIR_NAME)
        val markerFile = File(appFiles, LANG_MARKER_NAME)

        try {
            tempZip.delete()
            tempExtractDir.deleteRecursively()
            tempExtractDir.mkdirs()

            onProgress(1)
            downloadWithAllowlistedHttps(lang.downloadUrl, tempZip) { pct ->
                // Map download progress to 1..75%
                onProgress((pct * 75) / 100)
            }

            onProgress(76)
            extractZipSafely(tempZip, tempExtractDir) { pct ->
                // Map extraction progress to 76..95%
                onProgress(76 + (pct * 19) / 100)
            }

            val modelRoot = findModelRoot(tempExtractDir)
                ?: throw IllegalStateException("Downloaded archive did not contain a valid Vosk model.")

            onProgress(96)
            oldDir.deleteRecursively()
            if (targetDir.exists()) {
                if (!targetDir.renameTo(oldDir)) {
                    targetDir.deleteRecursively()
                }
            }
            if (!modelRoot.renameTo(targetDir)) {
                modelRoot.copyRecursively(targetDir, overwrite = true)
            }
            if (!isValidVoskModelRoot(targetDir)) {
                // Restore previous model if replacement did not pass validation
                targetDir.deleteRecursively()
                if (oldDir.exists()) oldDir.renameTo(targetDir)
                throw IllegalStateException("Installed Vosk model failed integrity check.")
            }

            oldDir.deleteRecursively()
            markerFile.writeText(lang.name)
            onProgress(100)
            Result.success(targetDir)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tempZip.delete() }
            runCatching { tempExtractDir.deleteRecursively() }
        }
    }

    private fun downloadWithAllowlistedHttps(
        startUrl: String,
        destination: File,
        onDownloadPercent: (Int) -> Unit,
    ) {
        var currentUrl = validateAllowedUrl(startUrl)
        var redirects = 0
        var connection: HttpURLConnection? = null

        try {
            while (true) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("Accept-Encoding", "identity")
                    setRequestProperty("User-Agent", "OnyxAndroidAssistant/1.0")
                }
                connection = conn
                conn.connect()

                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Download redirect missing Location header.")
                    conn.disconnect()
                    connection = null
                    redirects++
                    if (redirects > MAX_REDIRECTS) {
                        throw IllegalStateException("Too many redirects while downloading Vosk model.")
                    }
                    val resolved = URL(URL(currentUrl), location).toString()
                    currentUrl = validateAllowedUrl(resolved)
                    continue
                }

                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code).")
                }

                val totalBytes = conn.contentLengthLong
                if (totalBytes > MAX_COMPRESSED_BYTES) {
                    throw IllegalStateException("Model file exceeds maximum allowed size.")
                }

                BufferedInputStream(conn.inputStream).use { input ->
                    FileOutputStream(destination).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var bytesReadTotal = 0L
                        var lastReportedPct = -1
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            bytesReadTotal += read
                            if (bytesReadTotal > MAX_COMPRESSED_BYTES) {
                                throw IllegalStateException("Model download exceeded size limit.")
                            }
                            output.write(buffer, 0, read)
                            if (totalBytes > 0L) {
                                val pct = ((bytesReadTotal * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    onDownloadPercent(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                onDownloadPercent(100)
                return
            }
        } finally {
            connection?.disconnect()
        }
    }

    private fun validateAllowedUrl(rawUrl: String): String {
        val parsed = URL(rawUrl)
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw SecurityException("Only HTTPS downloads are allowed for speech models.")
        }
        val host = parsed.host.lowercase()
        if (host !in ALLOWED_HOSTS) {
            throw SecurityException("Blocked untrusted download host: $host")
        }
        return parsed.toString()
    }

    private fun extractZipSafely(
        zipFile: File,
        extractRoot: File,
        onExtractPercent: (Int) -> Unit,
    ) {
        val canonicalRoot = extractRoot.canonicalPath + File.separator
        val buffer = ByteArray(16 * 1024)
        var totalUncompressed = 0L
        var entryCount = 0
        var processedCompressedApprox = 0L
        val zipSize = zipFile.length().coerceAtLeast(1L)

        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw SecurityException("Archive contains too many entries.")
                }

                val outFile = File(extractRoot, entry.name)
                val canonicalTarget = outFile.canonicalPath
                if (canonicalTarget != extractRoot.canonicalPath && !canonicalTarget.startsWith(canonicalRoot)) {
                    throw SecurityException("Archive entry escapes extraction directory.")
                }

                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val count = zis.read(buffer)
                            if (count < 0) break
                            totalUncompressed += count
                            if (totalUncompressed > MAX_UNCOMPRESSED_BYTES) {
                                throw SecurityException("Extracted model exceeds maximum allowed size.")
                            }
                            fos.write(buffer, 0, count)
                        }
                        fos.flush()
                    }
                }
                if (entry.compressedSize > 0L) {
                    processedCompressedApprox += entry.compressedSize
                    val pct = ((processedCompressedApprox * 100L) / zipSize).toInt().coerceIn(0, 100)
                    onExtractPercent(pct)
                }
                zis.closeEntry()
            }
        }
        onExtractPercent(100)
    }

    private fun findModelRoot(extractDir: File): File? {
        if (isValidVoskModelRoot(extractDir)) return extractDir
        val children = extractDir.listFiles().orEmpty()
        return children.firstOrNull { it.isDirectory && isValidVoskModelRoot(it) }
    }

    private fun isValidVoskModelRoot(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val confDir = File(dir, "conf")
        val amDir = File(dir, "am")
        return confDir.exists() && confDir.isDirectory && amDir.exists() && amDir.isDirectory
    }
}
