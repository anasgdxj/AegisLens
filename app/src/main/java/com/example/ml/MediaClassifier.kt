package com.example.ml

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.abs

data class MediaClassificationResult(
    val label: String,
    val confidence: Float,
    val shouldShield: Boolean,
    val engineName: String,
    val latencyMs: Long,
    val explanation: String
)

interface MediaClassifier {
    val engineName: String
    suspend fun classifyBitmap(bitmap: Bitmap, threshold: Float): MediaClassificationResult
}

/**
 * Fast, zero-network on-device visual heuristic classifier.
 * Never uploads raw media; runs locally as the default and fast fallback engine.
 */
class OnDeviceHeuristicClassifier : MediaClassifier {
    override val engineName: String = "On-Device Local Heuristic Engine"

    override suspend fun classifyBitmap(
        bitmap: Bitmap,
        threshold: Float
    ): MediaClassificationResult = withContext(Dispatchers.Default) {
        val startMs = System.currentTimeMillis()
        val sampleW = 48
        val sampleH = 48
        val scaled = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)

        var warmTonePixels = 0
        var highSatPixels = 0
        var highContrastEdges = 0
        var prevLum = -1
        val total = sampleW * sampleH

        for (y in 0 until sampleH) {
            for (x in 0 until sampleW) {
                val px = scaled.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)

                val maxC = maxOf(r, g, b)
                val minC = minOf(r, g, b)
                val sat = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
                if (sat > 0.55f && maxC > 90) {
                    highSatPixels++
                }
                if (r > 95 && g > 40 && b > 20 && (maxC - minC) > 15 && r > g && r > b && abs(r - g) > 15) {
                    warmTonePixels++
                }
                val lum = (r * 299 + g * 587 + b * 114) / 1000
                if (prevLum >= 0 && abs(lum - prevLum) > 48) {
                    highContrastEdges++
                }
                prevLum = lum
            }
        }
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        val warmRatio = warmTonePixels.toFloat() / total
        val satRatio = highSatPixels.toFloat() / total
        val edgeRatio = highContrastEdges.toFloat() / total

        // Weighted heuristic score bounded to [0.05, 0.96]
        val rawScore = (warmRatio * 0.55f + satRatio * 0.30f + edgeRatio * 0.25f)
            .coerceIn(0.05f, 0.96f)
        val shouldShield = rawScore >= threshold
        val label = when {
            rawScore >= 0.72f -> "High Visual Stimulation / Skin-Tone Cluster"
            rawScore >= 0.45f -> "Moderate Visual Trigger Potential"
            else -> "Clean / Low-Risk Frame"
        }
        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

        MediaClassificationResult(
            label = label,
            confidence = rawScore,
            shouldShield = shouldShield,
            engineName = engineName,
            latencyMs = latency,
            explanation = "Local pixel-grid heuristic (${(warmRatio * 100).toInt()}% warm-tone, ${(satRatio * 100).toInt()}% high-saturation, ${(edgeRatio * 100).toInt()}% edge density). Threshold=${(threshold * 100).toInt()}%."
        )
    }
}

/**
 * Pluggable Gemini Vision classifier (opt-in only) with automatic failover to
 * gemini-3.5-flash-lite and fallback to OnDeviceHeuristicClassifier if needed.
 */
class GeminiVisionMediaClassifier(
    private val localFallback: MediaClassifier = OnDeviceHeuristicClassifier()
) : MediaClassifier {
    override val engineName: String = "Gemini Vision + Local Fallback"

    private val schema = Schema.obj(
        properties = mapOf(
            "label" to Schema.string(description = "Concise visual safety classification label"),
            "riskScore" to Schema.double(description = "Confidence score from 0.0 (safe/neutral) to 1.0 (distracting/explicit/sensitive)"),
            "explanation" to Schema.string(description = "Short neutral reason without graphic detail")
        )
    )

    private fun visionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = visionConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = visionConfig(ThinkingLevel.MINIMAL)
        )
    }

    override suspend fun classifyBitmap(
        bitmap: Bitmap,
        threshold: Float
    ): MediaClassificationResult {
        val startMs = System.currentTimeMillis()
        val resized = scaleDownForPayload(bitmap, 768)
        val prompt = content {
            image(resized)
            text(
                "Evaluate this image strictly for digital discipline & safe-feed filtering " +
                    "(e.g. suggestive/explicit imagery, addictive clickbait thumbnails, gambling ads, or neutral educational/UI content). " +
                    "Return JSON with label, riskScore (0.0 to 1.0), and brief neutral explanation."
            )
        }

        return try {
            val jsonRaw = runWithTransientFailover { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            val json = JSONObject(jsonRaw)
            val label = json.optString("label", "Classified Frame")
            val score = json.optDouble("riskScore", 0.25).toFloat().coerceIn(0f, 1f)
            val explanation = json.optString("explanation", "Analyzed via Gemini Vision.")
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

            MediaClassificationResult(
                label = label,
                confidence = score,
                shouldShield = score >= threshold,
                engineName = "Gemini Vision (gemini-4-hydrogen)",
                latencyMs = latency,
                explanation = explanation
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud vision unavailable; degrading gracefully to local heuristic", e)
            val local = localFallback.classifyBitmap(bitmap, threshold)
            local.copy(
                engineName = "${local.engineName} (Fallback)",
                explanation = "${local.explanation} [Cloud fallback reason: ${e.localizedMessage ?: "Unavailable"}]"
            )
        }
    }

    private suspend fun <T> runWithTransientFailover(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(25_000L) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary vision model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary vision model transient error; failing over", e)
        }
        return withTimeout(35_000L) { block(fallbackModel) }
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) return false
            return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                listOf("unavailable", "overloaded", "high demand", "quota", "rate limit").any { it in msg }
        }
        return false
    }

    private fun scaleDownForPayload(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxDim && h <= maxDim) return source
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(source, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
    }

    companion object {
        private const val TAG = "GeminiVisionClassifier"
    }
}
