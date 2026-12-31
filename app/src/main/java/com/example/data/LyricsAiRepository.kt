package com.example.data

import android.util.Log
import android.content.Context
import android.net.Uri
import com.google.firebase.ai.type.content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "LyricsAiRepository"
private const val PRIMARY_TIMEOUT_MS = 75_000L
private const val FALLBACK_TIMEOUT_MS = 90_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface LyricsAiResult {
    data class Success(val lrcText: String) : LyricsAiResult
    data class Error(val message: String) : LyricsAiResult
}

interface LyricsAiRepository {
    suspend fun alignKaraokeLyrics(
        context: Context,
        uri: Uri,
        format: String,
        durationMs: Long,
        suppliedLyrics: List<String>,
    ): LyricsAiResult
}

class FirebaseLyricsAiRepository : LyricsAiRepository {

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency snappy.
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    override suspend fun alignKaraokeLyrics(
        context: Context,
        uri: Uri,
        format: String,
        durationMs: Long,
        suppliedLyrics: List<String>,
    ): LyricsAiResult {
        if (uri.scheme !in setOf("content", "file") || durationMs <= 0L) {
            return LyricsAiResult.Error("Selecciona un audio local válido.")
        }
        // 12 MiB raw leaves room for base64 + text within the 20 MB request limit.
        val maxBytes = 12 * 1024 * 1024
        val durationSec = (durationMs + 999L) / 1_000L
        if (suppliedLyrics.sumOf { it.length } > 40_000) {
            return LyricsAiResult.Error("La letra es demasiado extensa para una sola solicitud.")
        }
        return try {
            val (bytes, mime) = withContext(Dispatchers.IO) {
                val detected = context.contentResolver.getType(uri).orEmpty().lowercase()
                val mimeType = when {
                    detected in setOf("audio/mpeg", "audio/mp3") || format.equals("MP3", true) -> "audio/mpeg"
                    detected in setOf("audio/wav", "audio/x-wav", "audio/wave") || format.equals("WAV", true) -> "audio/wav"
                    detected in setOf("audio/mp4", "audio/x-m4a", "audio/m4a") || format.equals("M4A", true) -> "audio/mp4"
                    detected == "audio/flac" || format.equals("FLAC", true) -> "audio/flac"
                    detected == "audio/ogg" || format.equals("OGG", true) -> "audio/ogg"
                    else -> throw IllegalArgumentException("Formato no compatible con auto-sync. Usa LRC o MP3/WAV/M4A/FLAC/OGG.")
                }
                val data = context.contentResolver.openInputStream(uri)?.use { stream ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = stream.read(buffer)
                        if (count < 0) break
                        if (output.size() + count > maxBytes) {
                            throw IllegalArgumentException("Audio mayor de 12 MiB. Importa un LRC o una copia comprimida.")
                        }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: throw IllegalArgumentException("No se pudo leer el audio local.")
                require(data.isNotEmpty()) { "El archivo de audio está vacío." }
                data to mimeType
            }
            val task = if (suppliedLyrics.isEmpty()) {
                "Transcribe únicamente las palabras claramente audibles en el archivo suministrado. No inventes ni completes partes inaudibles."
            } else {
                "Alinea literalmente cada línea de la letra suministrada con su instante de inicio audible. Conserva texto, orden y repeticiones exactamente. Si no coincide con el audio, devuelve SIN_ALINEACION. Letra suministrada:\n" + suppliedLyrics.joinToString("\n")
            }
            val instructions = """
                Analiza exclusivamente este archivo de audio, duración aproximada $durationSec segundos.
                $task
                Usa el tiempo real desde el inicio del archivo; conserva las pausas instrumentales.
                Devuelve solo líneas [mm:ss.xx]texto, ordenadas y con tiempos únicos dentro de la duración.
                No repartas líneas uniformemente. Si no hay voz clara o no puedes alinear, devuelve SIN_ALINEACION.
                No busques ni reconstruyas letras a partir del título, conocimientos previos o fuentes externas.
            """.trimIndent()
            val input = content {
                inlineData(bytes, mime)
                text(instructions)
            }
            val raw = runWithFallback { model -> model.generateContent(input).text.orEmpty() }
            val lrc = com.example.audio.LrcParser.stripCodeFences(raw)
            if (com.example.audio.LrcParser.validateAlignment(lrc, durationMs, suppliedLyrics).isNullOrEmpty()) {
                LyricsAiResult.Error("No se obtuvo una alineación válida. Se conserva tu letra anterior; puedes importar LRC o ajustar a mano.")
            } else {
                LyricsAiResult.Success(lrc)
            }
        } catch (e: TimeoutCancellationException) {
            LyricsAiResult.Error("El análisis tardó demasiado. Tu letra anterior se conserva.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            LyricsAiResult.Error(e.message ?: "Archivo no compatible.")
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI audio alignment failed", e)
            LyricsAiResult.Error("No se pudo sincronizar con Gemini. Comprueba la red y configuración; tu letra anterior se conserva.")
        }
    }
}
