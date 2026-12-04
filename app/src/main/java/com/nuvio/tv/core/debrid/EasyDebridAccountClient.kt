package com.nuvio.tv.core.debrid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object EasyDebridAccountClient {
    private val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()

    suspend fun resolveSource(apiKey: String, source: String): DirectDebridResolveResult {
        if (apiKey.isBlank() || apiKey.any { it.isWhitespace() } || source.isBlank()) return DirectDebridResolveResult.Error
        return try {
            withContext(Dispatchers.IO) {
                val body = JSONObject().put("url", source).toString().toRequestBody("application/json".toMediaType())
                val request = Request.Builder().url("https://easydebrid.com/api/v1/link/generate")
                    .header("Authorization", "Bearer $apiKey").header("Accept", "application/json").post(body).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use DirectDebridResolveResult.Error
                    val input = response.body?.source() ?: return@use DirectDebridResolveResult.Error
                    if (input.request(4L * 1024 * 1024 + 1)) return@use DirectDebridResolveResult.Error
                    val files = JSONObject(input.readUtf8()).optJSONArray("files")
                        ?: return@use DirectDebridResolveResult.Stale
                    val videos = (0 until files.length()).mapNotNull { index ->
                        val file = files.optJSONObject(index) ?: return@mapNotNull null
                        val name = file.optString("filename")
                        if (name.substringAfterLast('.', "").lowercase() !in setOf("mp4","mkv","webm","mov","avi","m4v","ts","m2ts")) return@mapNotNull null
                        val url = file.optString("url").takeIf { it.startsWith("https://") } ?: return@mapNotNull null
                        DirectDebridResolveResult.Success(url, name, file.optLong("size", -1).takeIf { it >= 0 })
                    }
                    videos.singleOrNull() ?: DirectDebridResolveResult.Stale
                }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { DirectDebridResolveResult.Error }
    }

    suspend fun validateApiKey(apiKey: String): Boolean {
        val key = apiKey.trim()
        if (key.isBlank() || key.any { it.isWhitespace() }) return false
        return try {
            withContext(Dispatchers.IO) {
                val request = Request.Builder().url("https://easydebrid.com/api/v1/user/details")
                    .header("Authorization", "Bearer $key").header("Accept", "application/json").get().build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use false
                    val source = response.body?.source() ?: return@use false
                    if (source.request(65537L)) return@use false
                    val root = JSONObject(source.readUtf8())
                    root.length() > 0 && !root.has("error") && !root.has("errors")
                }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }
}
