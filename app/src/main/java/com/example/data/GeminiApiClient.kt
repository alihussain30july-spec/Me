package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Base64
import com.example.model.AiEnhancementResult
import com.example.model.UserPreferences
import com.example.model.VideoMetadata
import com.example.model.ViralClip
import com.example.model.formatTimeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class GeminiApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun testApiKey(
        apiKey: String,
        model: String = UserPreferences.DEFAULT_GEMINI_MODEL
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter your Gemini API key first."))
        }
        try {
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(
                        JSONObject().put("text", "Reply with exactly: OK")
                    ))
                ))
            }
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val request = Request.Builder()
                .url(url)
                .header("x-goog-api-key", cleanKey)
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = extractErrorMessage(rawBody, response.code)
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }
                Result.success("Connected to $model successfully.")
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error: ${e.localizedMessage ?: "Failed to reach Gemini API."}"))
        }
    }

    /**
     * Multimodal clip enhancement using the user's own locally-stored Gemini API key.
     * Sends compact sampled keyframes + audio signal stats to generate authentic viral hooks,
     * punchy titles, descriptions, hashtags, and caption script lines.
     */
    suspend fun enhanceClip(
        context: Context,
        apiKey: String,
        model: String,
        metadata: VideoMetadata,
        clip: ViralClip
    ): Result<AiEnhancementResult> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Add your free Gemini API key in AI & Tools to enable AI hooks and captions.")
            )
        }

        val frameBase64List = sampleKeyframes(context, metadata, clip.startMs, clip.endMs, count = 4)
        val prompt = buildString {
            append("You are an expert short-form viral video editor for YouTube Shorts, Instagram Reels, and TikTok.\n")
            append("Analyze these keyframes from a ${clip.durationMs / 1000}s vertical clip ")
            append("(${formatTimeMs(clip.startMs)} to ${formatTimeMs(clip.endMs)}) taken from '${metadata.displayName}'.\n")
            append("On-device signal metrics (0-100): ")
            append("overall virality=${clip.viralityScore}, energy=${clip.breakdown.energy}, ")
            append("peaks=${clip.breakdown.peaks}, pacing=${clip.breakdown.pacing}, ")
            append("sceneChanges=${clip.breakdown.scenes}, hook=${clip.breakdown.hook}.\n")
            append("Peak moments occur at offsets: ")
            val peakOffsets = clip.peakTimesMs.take(6).joinToString(", ") { "${((it - clip.startMs).coerceAtLeast(0L) / 1000L)}s" }
            append(peakOffsets.ifBlank { "none" }).append(".\n\n")
            append("Return ONLY valid JSON with these exact keys:\n")
            append("- title: punchy curiosity-driven title under 62 chars (no emojis overload)\n")
            append("- description: 1-2 engaging sentences for YouTube Shorts / Reels\n")
            append("- hashtags: array of 6 relevant lowercase hashtags without #\n")
            append("- hookReason: short 4-8 word explanation of why viewers stay watching\n")
            append("- transcript: natural high-retention spoken/overlay caption script matching the visual action in these frames (about 2-4 words per second of clip, plain sentences)\n")
            append("- scoreBoost: integer from -5 to +12 reflecting visual hook strength\n")
        }

        val parts = JSONArray().apply {
            put(JSONObject().put("text", prompt))
            for (b64 in frameBase64List) {
                put(JSONObject().put("inlineData", JSONObject().apply {
                    put("mimeType", "image/jpeg")
                    put("data", b64)
                }))
            }
        }

        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("temperature", 0.7)
                put("maxOutputTokens", 1024)
            })
        }

        val modelsToTry = listOf(model, UserPreferences.FALLBACK_GEMINI_MODEL).distinct()
        var lastError: String = "Gemini request failed."

        for (candidateModel in modelsToTry) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$candidateModel:generateContent"
                val request = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", cleanKey)
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                client.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        lastError = extractErrorMessage(rawBody, response.code)
                        if (response.code == 400 || response.code == 401 || response.code == 403) {
                            return@withContext Result.failure(IllegalStateException(lastError))
                        }
                        return@use // try fallback model on 429/503/404
                    }

                    val jsonText = JSONObject(rawBody)
                        .optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        .orEmpty()
                        .trim()
                        .removePrefix("```json")
                        .removePrefix("```")
                        .removeSuffix("```")
                        .trim()

                    if (jsonText.isBlank()) {
                        return@withContext Result.failure(IllegalStateException("Gemini returned an empty response."))
                    }

                    val obj = JSONObject(jsonText)
                    val tagsArr = obj.optJSONArray("hashtags")
                    val tags = buildList {
                        if (tagsArr != null) {
                            for (i in 0 until tagsArr.length()) {
                                val t = tagsArr.optString(i).trim().removePrefix("#").replace(" ", "")
                                if (t.isNotBlank()) add(t)
                            }
                        }
                    }.ifEmpty { listOf("shorts", "reels", "viral", "clipfast") }

                    return@withContext Result.success(
                        AiEnhancementResult(
                            transcript = obj.optString("transcript").trim(),
                            title = obj.optString("title").trim().ifBlank { clip.title },
                            description = obj.optString("description").trim().ifBlank { clip.description },
                            hashtags = tags,
                            hookReason = obj.optString("hookReason").trim().ifBlank { clip.hookReason },
                            suggestedScoreBoost = obj.optInt("scoreBoost", 0).coerceIn(-5, 12)
                        )
                    )
                }
            } catch (e: Exception) {
                lastError = e.localizedMessage ?: "Failed to parse Gemini AI response."
            }
        }
        Result.failure(IllegalStateException(lastError))
    }

    private fun sampleKeyframes(
        context: Context,
        metadata: VideoMetadata,
        startMs: Long,
        endMs: Long,
        count: Int
    ): List<String> {
        val retriever = MediaMetadataRetriever()
        val results = mutableListOf<String>()
        try {
            if (metadata.localFile != null && metadata.localFile.exists()) {
                retriever.setDataSource(metadata.localFile.absolutePath)
            } else {
                retriever.setDataSource(context, metadata.uri)
            }
            val span = (endMs - startMs).coerceAtLeast(1000L)
            for (i in 0 until count) {
                val frac = (i + 0.5) / count.toDouble()
                val timeUs = (startMs + (span * frac).toLong()) * 1000L
                val bmp = try {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            384,
                            384
                        )
                    } else {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                } catch (_: Exception) {
                    null
                }
                if (bmp != null) {
                    val out = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
                    results.add(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                    bmp.recycle()
                }
            }
        } catch (_: Exception) {
            // Leave list partial or empty; text metadata still gets analyzed.
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
        return results
    }

    private fun extractErrorMessage(rawBody: String, code: Int): String {
        return try {
            val errObj = JSONObject(rawBody).optJSONObject("error")
            val msg = errObj?.optString("message").orEmpty()
            if (msg.isNotBlank()) "Gemini API ($code): $msg" else "Gemini API error HTTP $code"
        } catch (_: Exception) {
            "Gemini API error HTTP $code"
        }
    }
}
