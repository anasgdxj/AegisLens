package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

sealed interface AiStreamState {
    data object Idle : AiStreamState
    data object Loading : AiStreamState
    data class Streaming(val text: String) : AiStreamState
    data class Success(val text: String) : AiStreamState
    data class Error(val message: String) : AiStreamState
}

/**
 * Firebase AI Logic Engine for AegisLens:
 * 1) Video Understanding via gemini-4-hydrogen
 * 2) Complex Policy & OS Architecture High-Thinking Advisor via gemini-4-hydrogen (ThinkingLevel.HIGH, no maxOutputTokens)
 */
class AegisAiEngine {

    private val videoModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = content {
                text(
                    "You are AegisLens Video Safety & Key-Info Analyzer. " +
                        "Summarize key visual/audio information, timeline highlights, potential distraction or sensitivity triggers, " +
                        "and recommended discipline actions concisely. Respond in the same language as the user prompt (Arabic or English)."
                )
            }
        )
    }

    // Reasoning advisor using the billing-free gemini-4-hydrogen model with ThinkingLevel.HIGH
    private val highThinkingModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            systemInstruction = content {
                text(
                    "You are the AegisLens Senior Digital Discipline & Android Security Architect. " +
                        "Provide accurate, realistic guidance separating on-device capabilities (local DNS VpnService, in-app Safe Browser, " +
                        "user-initiated media scanning, cooldown commitment locks) from OS boundaries (Android app sandboxing, " +
                        "encrypted/DRM app FLAG_SECURE restrictions, encrypted DoH bypasses). Never exaggerate blocking guarantees. " +
                        "Respond clearly in the user's language (Arabic or English)."
                )
            }
        )
    }

    fun analyzeVideoStream(
        videoBytes: ByteArray,
        mimeType: String,
        userPrompt: String
    ): Flow<AiStreamState> = flow {
        if (videoBytes.size > MAX_INLINE_BYTES) {
            emit(
                AiStreamState.Error(
                    "Selected video exceeds 18 MB inline limit (${videoBytes.size / (1024 * 1024)} MB). Please pick a shorter clip."
                )
            )
            return@flow
        }

        emit(AiStreamState.Loading)
        try {
            val prompt = content {
                inlineData(videoBytes, mimeType)
                text(userPrompt)
            }
            val buffer = StringBuilder()
            withTimeout(55_000L) {
                videoModel.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        emit(AiStreamState.Streaming(buffer.toString()))
                    }
                }
            }
            val finalOutput = buffer.toString()
            if (finalOutput.isNotBlank()) {
                emit(AiStreamState.Success(finalOutput))
            } else {
                emit(AiStreamState.Error("Gemini 4 Hydrogen returned an empty analysis."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Video analysis timed out", e)
            emit(AiStreamState.Error("Video analysis timed out. Try a shorter clip or check connectivity."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Video analysis failed", e)
            emit(AiStreamState.Error(e.localizedMessage ?: "Video analysis failed."))
        }
    }

    fun askHighThinkingAdvisorStream(query: String): Flow<AiStreamState> = flow {
        emit(AiStreamState.Loading)
        try {
            val buffer = StringBuilder()
            withTimeout(60_000L) {
                highThinkingModel.generateContentStream(query).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        emit(AiStreamState.Streaming(buffer.toString()))
                    }
                }
            }
            val finalOutput = buffer.toString()
            if (finalOutput.isNotBlank()) {
                emit(AiStreamState.Success(finalOutput))
            } else {
                emit(AiStreamState.Error("Gemini 4 Hydrogen returned an empty response."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini advisor request timed out", e)
            emit(AiStreamState.Error("Deep reasoning timed out. Try narrowing your question."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "High-thinking query failed", e)
            emit(AiStreamState.Error(e.localizedMessage ?: "Gemini advisor request failed."))
        }
    }

    companion object {
        private const val TAG = "AegisAiEngine"
        private const val MAX_INLINE_BYTES = 18 * 1024 * 1024
    }
}
