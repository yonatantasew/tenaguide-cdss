package org.lmhprep.clinicalvoice.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.lmhprep.clinicalvoice.BuildConfig
import java.io.File
import java.util.concurrent.TimeUnit

data class CdssAskResult(
    val answer: String,
    val urgency: String,
    val citationsSummary: String,
    val transcript: String? = null,
    val ttsAudioBase64: String? = null,
    val ttsMimeType: String? = null,
)

object CdssResponseParser {
    fun parseAskJson(rawJson: String): CdssAskResult {
        val obj = JSONObject(rawJson)
        val answer = obj.optString("answer", "")
        val urgency = obj.optString("urgency", "routine")
        val arr = obj.optJSONArray("citations")
        val citations = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val c = arr.getJSONObject(i)
                    add("${c.optString("section_id")}: ${c.optString("title")}")
                }
            }
        }.joinToString(" | ")
        val transcript = obj.optString("transcript", "").takeIf { it.isNotBlank() }
        val ttsB64 = obj.optString("tts_audio_base64", "").takeIf { it.isNotBlank() && it != "null" }
        val ttsMime = obj.optString("tts_mime_type", "").takeIf { it.isNotBlank() && it != "null" }
        return CdssAskResult(
            answer = answer,
            urgency = urgency,
            citationsSummary = citations,
            transcript = transcript,
            ttsAudioBase64 = ttsB64,
            ttsMimeType = ttsMime,
        )
    }
}

class CdssHttpException(val code: Int, message: String) : RuntimeException(message)

class CdssApiClient(
    private val baseUrl: String = BuildConfig.CDSS_BASE_URL,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun ask(query: String, language: String = "en"): CdssAskResult =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("query", query)
                .put("language", language)
                .put("top_k", 3)
                .put("include_tts", true)
                .toString()

            val req = Request.Builder()
                .url("$baseUrl/v1/ask")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw CdssHttpException(resp.code, "HTTP ${resp.code}: $body")
                }
                CdssResponseParser.parseAskJson(body)
            }
        }

    suspend fun voiceAsk(audioFile: File, language: String = "en", includeTts: Boolean = true): CdssAskResult =
        withContext(Dispatchers.IO) {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "audio",
                    audioFile.name,
                    audioFile.asRequestBody("audio/mp4".toMediaType()),
                )
                .addFormDataPart("language", language)
                .addFormDataPart("include_tts", includeTts.toString())
                .build()

            val req = Request.Builder()
                .url("$baseUrl/v1/voice/ask")
                .post(body)
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw CdssHttpException(resp.code, "HTTP ${resp.code}: $raw")
                }
                CdssResponseParser.parseAskJson(raw)
            }
        }
}
