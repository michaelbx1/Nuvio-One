package com.nuvio.tv.core.cloud

import com.nuvio.tv.core.debrid.DebridProviders
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@Singleton
class AllDebridCloudLibraryProviderApi @Inject constructor() : CloudLibraryProviderApi {
    override val provider = DebridProviders.AllDebrid
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()

    private suspend fun request(key: String, endpoint: String, fields: List<Pair<String, String>> = emptyList()): JSONObject =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url("https://api.alldebrid.com/$endpoint")
                .header("Authorization", "Bearer $key").header("Accept", "application/json")
            if (endpoint == "v4/user") builder.get() else {
                val form = FormBody.Builder()
                fields.forEach { (name, value) -> form.add(name, value) }
                builder.post(form.build())
            }
            client.newCall(builder.build()).execute().use { response ->
                check(response.isSuccessful) { "AllDebrid request failed (${response.code})" }
                val body = response.body ?: error("Missing response")
                val source = body.source()
                check(!source.request(16L * 1024 * 1024 + 1)) { "AllDebrid response too large" }
                val root = JSONObject(source.readUtf8())
                check(root.optString("status") == "success") { "AllDebrid rejected the request" }
                root.getJSONObject("data")
            }
        }

    suspend fun validateApiKey(key: String): Boolean = try {
        key.isNotBlank() && key.none { it.isWhitespace() } && request(key, "v4/user").optJSONObject("user") != null
    } catch (e: CancellationException) { throw e } catch (_: Exception) { false }

    private fun JSONObject.rows(key: String): List<JSONObject> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }
    private fun JSONObject.str(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    private data class Entry(val path: String, val link: String?, val bytes: Long?) {
        fun playable() = link?.startsWith("https://") == true &&
            path.substringAfterLast('.', "").lowercase() in setOf("mkv","mp4","avi","mov","m4v","webm","ts","m2ts","mpg","mpeg")
    }
    private fun flatten(nodes: List<JSONObject>, prefix: String = "", depth: Int = 0): List<Entry> {
        if (depth > 32) return emptyList()
        return nodes.flatMap { node ->
            val name = node.str("n") ?: return@flatMap emptyList()
            val path = if (prefix.isEmpty()) name else "$prefix/$name"
            val children = node.rows("e")
            if (children.isNotEmpty()) flatten(children, path, depth + 1)
            else listOf(Entry(path, node.str("l"), node.str("s")?.toLongOrNull()))
        }
    }
    private suspend fun entries(key: String, ids: List<String>): Map<String,List<Entry>> {
        val result = mutableMapOf<String,List<Entry>>()
        for (batch in ids.chunked(20)) {
            val data = request(key, "v4/magnet/files", batch.map { "id[]" to it })
            for (row in data.rows("magnets")) {
                val id = row.str("id") ?: continue
                if (id in batch && row.isNull("error")) result[id] = flatten(row.rows("files"))
            }
        }
        return result
    }
    override suspend fun listItems(apiKey: String): Result<List<CloudLibraryItem>> = try {
        val rows = request(apiKey, "v4.1/magnet/status").rows("magnets")
        val ids = rows.filter { it.str("statusCode") == "4" }.mapNotNull { it.str("id")?.takeIf { id -> id.toLongOrNull()?.let { n -> n > 0 } == true } }
        val files = entries(apiKey, ids)
        Result.success(rows.mapNotNull { row ->
            val id = row.str("id")?.takeIf { it.toLongOrNull()?.let { n -> n > 0 } == true } ?: return@mapNotNull null
            val name = row.str("filename") ?: return@mapNotNull null
            CloudLibraryItem(provider.id, provider.displayName, id, CloudLibraryItemType.Torrent, name,
                status = row.str("status"), sizeBytes = row.str("size")?.toLongOrNull(),
                files = files[id].orEmpty().map { CloudLibraryFile(it.path, it.path, it.bytes, playable = it.playable()) }.distinctBy { it.id })
        }.distinctBy { it.id })
    } catch (e: CancellationException) { throw e } catch (_: Exception) {
        Result.failure(IllegalStateException("Could not refresh AllDebrid cloud"))
    }
    override suspend fun resolvePlayback(apiKey: String, item: CloudLibraryItem, file: CloudLibraryFile): CloudLibraryPlaybackResult {
        if (!file.playable || item.providerId != provider.id || item.id.toLongOrNull()?.let { it > 0 } != true) return CloudLibraryPlaybackResult.NotPlayable
        return try {
            val entry = entries(apiKey, listOf(item.id))[item.id].orEmpty().singleOrNull { it.path == file.id && it.playable() }
                ?: return CloudLibraryPlaybackResult.NotPlayable
            val link = entry.link ?: return CloudLibraryPlaybackResult.NotPlayable
            val data = request(apiKey, "v4/link/unlock", listOf("link" to link))
            val url = data.str("link")?.takeIf { it.startsWith("https://") } ?: return CloudLibraryPlaybackResult.Failed()
            CloudLibraryPlaybackResult.Success(url, data.str("filename") ?: file.name, data.str("filesize")?.toLongOrNull() ?: file.sizeBytes)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { CloudLibraryPlaybackResult.Failed() }
    }
}
