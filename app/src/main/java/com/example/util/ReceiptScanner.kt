package com.example.util

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device ML Kit Text Recognition wrapper for scanning receipt photos and mobile screenshots.
 * Runs 100% locally on the device without requiring internet connectivity or cloud accounts.
 */
object ReceiptScanner {

    private const val SCAN_CACHE_DIR = "receipt_scans"
    private const val STALE_FILE_AGE_MILLIS = 60L * 60L * 1000L // 1 hour

    fun createTempScanImageUri(context: Context): Pair<Uri, File> {
        val cacheDir = File(context.cacheDir, SCAN_CACHE_DIR).apply { mkdirs() }
        cleanupStaleTempFiles(cacheDir)
        val photoFile = File(cacheDir, "scan_${System.currentTimeMillis()}.jpg")
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, photoFile)
        return uri to photoFile
    }

    suspend fun scanImageUri(context: Context, uri: Uri): Result<ScannedReceiptResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val inputImage = InputImage.fromFilePath(context, uri)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    val visionText = suspendCancellableCoroutine { continuation ->
                        recognizer.process(inputImage)
                            .addOnSuccessListener { result ->
                                if (continuation.isActive) {
                                    continuation.resume(result)
                                }
                            }
                            .addOnFailureListener { error ->
                                if (continuation.isActive) {
                                    continuation.resumeWithException(error)
                                }
                            }
                    }

                    val ocrLines = visionText.textBlocks.flatMap { block ->
                        block.lines.map { line ->
                            val box = line.boundingBox
                            OcrTextLine(
                                text = line.text,
                                top = box?.top ?: 0,
                                bottom = box?.bottom ?: 0,
                                left = box?.left ?: 0,
                                right = box?.right ?: 0,
                            )
                        }
                    }

                    if (ocrLines.isNotEmpty()) {
                        ReceiptOcrParser.parseLines(ocrLines)
                    } else {
                        ReceiptOcrParser.parseRawText(visionText.text)
                    }
                } finally {
                    recognizer.close()
                }
            }
        }

    fun deleteTempFileQuietly(file: File?) {
        runCatching {
            if (file != null && file.exists()) {
                file.delete()
            }
        }
    }

    private fun cleanupStaleTempFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - STALE_FILE_AGE_MILLIS
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (file.lastModified() < cutoff) {
                    file.delete()
                }
            }
        }
    }
}
