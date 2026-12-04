package com.nuvio.tv.core.cloud

import com.nuvio.tv.core.debrid.DebridProviders
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@Singleton
class DebridLinkCloudLibraryProviderApi @Inject constructor() : CloudLibraryProviderApi {
    override val provider = DebridProviders.DebridLink
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()

    private suspend fun request(key: String, endpoint: String): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("https://debrid-link.com/api/v2/$endpoint")
            .header("Authorization", "Bearer $key").header("Accept", "application/json").get().build()
        client.newCall(req).execute().use { response ->
            check(response.isSuccessful) { "Debrid-Link request failed (${response.code})" }
            val source = response.body?.source() ?: error("Missing response")
            check(!source.request(16L * 1024 * 1024 + 1)) { "Debrid-Link response too large" }
            val root = JSONObject(source.readUtf8())
            check(root.optBoolean("success")) { "Debrid-Link rejected the request" }
            root
        }
    }

    suspend fun validateApiKey(key: String): Boolean = try {
        key.isNotBlank() && key.none { it.isWhitespace() } &&
            request(key, "account/infos").optJSONObject("value") != null
    } catch (e: CancellationException) { throw e } catch (_: Exception) { false }

    private fun JSONObject.str(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.rows(key: String): List<JSONObject> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    private suspend fun listRows(key: String): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        val seen = mutableSetOf<String>()
        for (offset in 0 until 10000 step 100) {
            val root = request(key, "seedbox/list?offset=$offset&limit=100")
            check(root.optJSONArray("value") != null) { "Invalid Debrid-Link listing" }
            val page = root.rows("value")
            var added = 0
            for (row in page) {
                val id = row.str("id") ?: continue
                if (seen.add(id)) { result.add(row); added++ }
            }
            if (page.size < 100 || added == 0) break
        }
        return result
    }

    private fun video(name: String) = name.substringAfterLast('.', "").lowercase() in
        setOf("mkv","mp4","avi","mov","m4v","webm","ts","m2ts","mpg","mpeg")
    private fun JSONObject.safeUrl() = str("downloadUrl")?.takeIf { it.startsWith("https://") }
    private fun JSONObject.fileKey() = str("id") ?: str("name")

    override suspend fun listItems(apiKey: String): Result<List<CloudLibraryItem>> = try {
        Result.success(listRows(apiKey).mapNotNull { row ->
            val id = row.str("id") ?: return@mapNotNull null
            val name = row.str("name") ?: return@mapNotNull null
            val files = row.rows("files").mapNotNull { file ->
                val filename = file.str("name") ?: return@mapNotNull null
                CloudLibraryFile(id = file.fileKey(), name = filename,
                    sizeBytes = file.str("size")?.toLongOrNull(),
                    playable = video(filename) && file.safeUrl() != null &&
                        file.str("downloadPercent")?.toDoubleOrNull()?.let { it >= 100 } != false)
            }
            CloudLibraryItem(providerId = provider.id, providerName = provider.displayName,
                id = id, type = CloudLibraryItemType.Torrent, name = name,
                sizeBytes = row.str("size")?.toLongOrNull(),
                progressFraction = row.str("downloadPercent")?.toFloatOrNull()?.coerceIn(0f,100f)?.div(100f),
                files = files)
        })
    } catch (e: CancellationException) { throw e } catch (_: Exception) {
        Result.failure(IllegalStateException("Could not refresh Debrid-Link cloud"))
    }

    override suspend fun resolvePlayback(apiKey: String, item: CloudLibraryItem, file: CloudLibraryFile): CloudLibraryPlaybackResult {
        if (!file.playable || item.providerId != provider.id) return CloudLibraryPlaybackResult.NotPlayable
        return try {
            val row = listRows(apiKey).singleOrNull { it.str("id") == item.id }
                ?: return CloudLibraryPlaybackResult.NotPlayable
            val entry = row.rows("files").singleOrNull { it.fileKey() == file.id && it.str("name") == file.name }
                ?: return CloudLibraryPlaybackResult.NotPlayable
            if (!video(file.name) || entry.str("downloadPercent")?.toDoubleOrNull()?.let { it < 100 } == true)
                return CloudLibraryPlaybackResult.NotPlayable
            val url = entry.safeUrl() ?: return CloudLibraryPlaybackResult.NotPlayable
            CloudLibraryPlaybackResult.Success(url, file.name, entry.str("size")?.toLongOrNull() ?: file.sizeBytes)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { CloudLibraryPlaybackResult.Failed() }
    }
}
