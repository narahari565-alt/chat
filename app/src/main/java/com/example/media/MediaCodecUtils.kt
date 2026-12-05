package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PreparedVideo(
    val chunksBase64: List<String>,
    val inlineBase64: String,
    val thumbnailBase64: String,
    val durationMs: Long,
    val mimeType: String
)

object MediaCodecUtils {
    private val bitmapCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun normalizePhone(raw: String): String {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return if (hasPlus) "+$digits" else digits
    }

    fun sanitizeHandle(raw: String): String =
        raw.trim().lowercase().removePrefix("@").replace(Regex("[^a-z0-9_]"), "")

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun decodeBase64ToBitmap(cacheKey: String, base64: String): Bitmap? {
        if (base64.isBlank()) return null
        bitmapCache.get(cacheKey)?.let { return it }
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bitmap != null) {
                bitmapCache.put(cacheKey, bitmap)
            }
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    suspend fun compressImageToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = 960,
        maxBase64Chars: Int = 580_000
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read image"))

            val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxSide / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val original = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Failed to decode image"))

            val scale = min(1f, maxDimension.toFloat() / max(original.width, original.height).toFloat())
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).roundToInt().coerceAtLeast(1),
                    (original.height * scale).roundToInt().coerceAtLeast(1),
                    true
                ).also { if (it != original) original.recycle() }
            } else {
                original
            }

            var quality = 80
            var base64 = ""
            while (quality >= 35) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (encoded.length <= maxBase64Chars || quality == 35) {
                    base64 = encoded
                    break
                }
                quality -= 12
            }
            scaled.recycle()

            if (base64.length > maxBase64Chars) {
                Result.failure(IllegalArgumentException("Image is too large even after compression."))
            } else {
                Result.success(base64)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun compressAvatarToBase64(context: Context, uri: Uri): Result<String> =
        compressImageToBase64(context, uri, maxDimension = 256, maxBase64Chars = 150_000)

    suspend fun prepareVideoForUpload(
        context: Context,
        uri: Uri
    ): Result<PreparedVideo> = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read selected video"))

            // Max ~2.5 MB raw so Base64 <= ~3.4M chars (6 chunks max)
            val maxRawBytes = 2_500_000
            if (bytes.size > maxRawBytes) {
                return@withContext Result.failure(
                    IllegalArgumentException("Video exceeds 2.5 MB sync limit. Please choose a shorter clip.")
                )
            }

            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            var thumbBase64 = ""
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val scale = min(1f, 480f / max(frame.width, frame.height).toFloat())
                    val scaledThumb = if (scale < 1f) {
                        Bitmap.createScaledBitmap(
                            frame,
                            (frame.width * scale).roundToInt().coerceAtLeast(1),
                            (frame.height * scale).roundToInt().coerceAtLeast(1),
                            true
                        ).also { if (it != frame) frame.recycle() }
                    } else frame
                    val out = ByteArrayOutputStream()
                    scaledThumb.compress(Bitmap.CompressFormat.JPEG, 70, out)
                    thumbBase64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    scaledThumb.recycle()
                }
            } finally {
                runCatching { retriever.release() }
            }

            val fullBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val mimeType = context.contentResolver.getType(uri) ?: "video/mp4"
            if (fullBase64.length <= 580_000) {
                Result.success(
                    PreparedVideo(
                        chunksBase64 = emptyList(),
                        inlineBase64 = fullBase64,
                        thumbnailBase64 = thumbBase64,
                        durationMs = durationMs,
                        mimeType = mimeType
                    )
                )
            } else {
                val chunkSize = 580_000
                val chunks = fullBase64.chunked(chunkSize)
                if (chunks.size > 6) {
                    Result.failure(IllegalArgumentException("Video is too large to sync."))
                } else {
                    Result.success(
                        PreparedVideo(
                            chunksBase64 = chunks,
                            inlineBase64 = "",
                            thumbnailBase64 = thumbBase64,
                            durationMs = durationMs,
                            mimeType = mimeType
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun writeBase64ToCacheFile(
        context: Context,
        fileName: String,
        base64: String
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val outFile = File(context.cacheDir, fileName)
            if (!outFile.exists() || outFile.length() == 0L) {
                val decoded = Base64.decode(base64, Base64.NO_WRAP)
                outFile.writeBytes(decoded)
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startTimeMs: Long = 0L

    fun start(): Result<Unit> {
        return try {
            stopSilently()
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(16000)
            mr.setAudioEncodingBitRate(24000)
            mr.setMaxDuration(120_000)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            outputFile = file
            startTimeMs = System.currentTimeMillis()
            Result.success(Unit)
        } catch (e: Exception) {
            stopSilently()
            Result.failure(e)
        }
    }

    fun currentAmplitude(): Int {
        return try {
            recorder?.maxAmplitude ?: 0
        } catch (_: Exception) {
            0
        }
    }

    fun elapsedMs(): Long = if (startTimeMs > 0L) System.currentTimeMillis() - startTimeMs else 0L

    fun stopAndEncode(): Result<Pair<String, Long>> {
        return try {
            val mr = recorder ?: return Result.failure(IllegalStateException("Not recording"))
            val durationMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(300L)
            mr.stop()
            mr.release()
            recorder = null
            startTimeMs = 0L

            val file = outputFile ?: return Result.failure(IllegalStateException("Audio file missing"))
            val bytes = file.readBytes()
            file.delete()
            outputFile = null

            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            if (encoded.length > 620_000) {
                Result.failure(IllegalArgumentException("Voice note too long; keep clips under 90s."))
            } else {
                Result.success(encoded to durationMs)
            }
        } catch (e: Exception) {
            stopSilently()
            Result.failure(e)
        }
    }

    fun cancel() {
        stopSilently()
        outputFile?.delete()
        outputFile = null
    }

    private fun stopSilently() {
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        startTimeMs = 0L
    }
}

class VoiceNotePlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    var activeMessageId: String? = null
        private set

    fun playOrToggle(
        messageId: String,
        base64Audio: String,
        onCompletion: () -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        val current = mediaPlayer
        if (activeMessageId == messageId && current != null) {
            if (current.isPlaying) {
                current.pause()
                return false
            } else {
                current.start()
                return true
            }
        }

        stop()
        return try {
            val file = File(context.cacheDir, "play_$messageId.m4a")
            if (!file.exists() || file.length() == 0L) {
                file.writeBytes(Base64.decode(base64Audio, Base64.NO_WRAP))
            }
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    activeMessageId = null
                    onCompletion()
                }
                start()
            }
            mediaPlayer = player
            activeMessageId = messageId
            true
        } catch (e: Exception) {
            stop()
            onError(e.localizedMessage ?: "Cannot play voice note")
            false
        }
    }

    fun progressFraction(): Float {
        val mp = mediaPlayer ?: return 0f
        return try {
            val dur = mp.duration.coerceAtLeast(1)
            (mp.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        } catch (_: Exception) {
            0f
        }
    }

    fun stop() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        activeMessageId = null
    }
}
