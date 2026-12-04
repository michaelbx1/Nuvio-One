package com.nuvio.tv.data.anilist

import java.util.concurrent.TimeUnit
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object AniListCommunityRating {
    private val client = OkHttpClient.Builder()
        .callTimeout(5, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
    private val lock = Mutex()
    private val cache = LinkedHashMap<String, Pair<Long, Int?>>()
    private var nextRequest = 0L

    suspend fun lookup(contentId: String): Int? {
        val prefix = contentId.substringBefore(':').lowercase()
        if (prefix != "anilist" && prefix != "mal") return null
        val id = contentId.substringAfter(':', "").substringBefore(':').toIntOrNull()
            ?.takeIf { it > 0 } ?: return null
        val key = "$prefix:$id"
        return lock.withLock {
            val now = SystemClock.elapsedRealtime()
            cache[key]?.let { if (now - it.first < 30 * 60 * 1000L) return@withLock it.second }
            if (now < nextRequest) return@withLock null
            nextRequest = now + 2100L
            val field = if (prefix == "mal") "idMal" else "id"
            val payload = JSONObject().put("query", "query { Media($field: $id, type: ANIME) { averageScore } }")
            val request = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            try {
                val result = execute(request)
                if (result.first == 429) {
                    nextRequest = SystemClock.elapsedRealtime() + 120_000L
                    return@withLock null
                }
                if (result.first !in 200..299) return@withLock null
                val media = JSONObject(result.second).optJSONObject("data")?.optJSONObject("Media")
                val score = media?.optInt("averageScore", -1)?.takeIf { it in 0..100 }
                cache[key] = SystemClock.elapsedRealtime() to score
                if (cache.size > 256) cache.remove(cache.keys.first())
                score
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    private suspend fun execute(request: Request): Pair<Int, String> =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            val body = response.body
                            val source = body?.source()
                            val limit = 65536L
                            if (source != null && source.request(limit + 1)) throw IOException("Response too large")
                            val result = response.code to (source?.readUtf8().orEmpty())
                            if (continuation.isActive) continuation.resume(result)
                        } catch (e: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(e)
                        }
                    }
                }
            })
        }
}
