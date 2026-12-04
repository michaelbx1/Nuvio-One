package com.nuvio.tv.core.debrid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object EasyDebridAccountClient {
    private val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()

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
