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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@Singleton
class PutIoCloudLibraryProviderApi @Inject constructor() : CloudLibraryProviderApi {
    override val provider = DebridProviders.PutIo
    private val base = "https://api.put.io/v2"
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun JSONObject.str(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    private fun JSONObject.id() = str("id")?.toLongOrNull()?.takeIf { it > 0 }
    private fun JSONObject.folder() = str("content_type") == "application/x-directory" || str("file_type") == "FOLDER"
    private fun JSONObject.video() = !folder() && (str("content_type")?.startsWith("video/") == true ||
        str("name")?.substringAfterLast('.', "")?.lowercase() in setOf("mp4","mkv","webm","mov","avi","m4v","ts","m2ts","mpg","mpeg"))

    private suspend fun request(key: String, path: String): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$base/$path").header("Authorization", "Bearer $key")
            .header("Accept", "application/json").get().build()
        client.newCall(req).execute().use { response ->
            check(response.isSuccessful) { "Put.io request failed (${response.code})" }
            val source = response.body?.source() ?: error("Missing response")
            check(!source.request(16L * 1024 * 1024 + 1)) { "Put.io response too large" }
            val root = JSONObject(source.readUtf8())
            check(root.str("status") == "OK") { "Put.io rejected the request" }
            root
        }
    }

    suspend fun validateApiKey(key: String): Boolean = try {
        key.isNotBlank() && key.none { it.isWhitespace() } && request(key, "account/info").optJSONObject("info") != null
    } catch (e: CancellationException) { throw e } catch (_: Exception) { false }

    private suspend fun listFolder(key: String, parent: Long): List<JSONObject> {
        var root = request(key, "files/list?parent_id=$parent&per_page=100")
        val result = mutableListOf<JSONObject>()
        val cursors = mutableSetOf<String>()
        repeat(100) {
            val rows = root.optJSONArray("files") ?: error("Invalid file listing")
            result.addAll((0 until rows.length()).mapNotNull { rows.optJSONObject(it) })
            val cursor = root.str("cursor") ?: return result
            check(cursors.add(cursor)) { "Repeated listing cursor" }
            root = request(key, "files/list/continue?cursor=${encode(cursor)}")
        }
        error("Put.io folder exceeds the listing limit")
    }

    private fun JSONObject.cloudFile(prefix: String = ""): CloudLibraryFile? {
        val id = id() ?: return null
        val name = str("name") ?: return null
        return CloudLibraryFile(id = id.toString(), name = prefix + name,
            sizeBytes = str("size")?.toLongOrNull(), mimeType = str("content_type"), playable = video())
    }

    override suspend fun listItems(apiKey: String): Result<List<CloudLibraryItem>> = try {
        val items = mutableListOf<CloudLibraryItem>()
        val seen = mutableSetOf<Long>()
        var folders = 0
        suspend fun walk(parent: Long, prefix: String, depth: Int): List<CloudLibraryFile> {
            check(depth <= 24 && ++folders <= 500) { "Put.io library exceeds browsing limit" }
            if (!seen.add(parent)) return emptyList()
            val files = mutableListOf<CloudLibraryFile>()
            for (row in listFolder(apiKey, parent)) {
                val id = row.id() ?: continue
                val name = row.str("name") ?: continue
                if (row.folder()) files.addAll(walk(id, "$prefix$name/", depth + 1))
                else row.cloudFile(prefix)?.let { files.add(it) }
            }
            return files
        }
        for (row in listFolder(apiKey, 0)) {
            val id = row.id() ?: continue
            val name = row.str("name") ?: continue
            val files = if (row.folder()) walk(id, "", 1) else listOfNotNull(row.cloudFile())
            if (files.isEmpty()) continue
            items.add(CloudLibraryItem(provider.id, provider.displayName, id.toString(), CloudLibraryItemType.File, name,
                status = "Ready", sizeBytes = files.mapNotNull { it.sizeBytes }.sum(), files = files.distinctBy { it.id }))
        }
        Result.success(items.distinctBy { it.id })
    } catch (e: CancellationException) { throw e } catch (_: Exception) {
        Result.failure(IllegalStateException("Could not refresh Put.io cloud"))
    }

    override suspend fun resolvePlayback(apiKey: String, item: CloudLibraryItem, file: CloudLibraryFile): CloudLibraryPlaybackResult {
        if (!file.playable || item.providerId != provider.id) return CloudLibraryPlaybackResult.NotPlayable
        val id = file.id?.toLongOrNull()?.takeIf { it > 0 } ?: return CloudLibraryPlaybackResult.NotPlayable
        return try {
            val info = request(apiKey, "files/$id").optJSONObject("file") ?: return CloudLibraryPlaybackResult.Failed()
            if (info.id() != id || !info.video()) return CloudLibraryPlaybackResult.NotPlayable
            val account = request(apiKey, "account/info?download_token=1")
            val token = account.str("download_token") ?: account.optJSONObject("info")?.str("download_token")
            if (token.isNullOrBlank() || token == apiKey) return CloudLibraryPlaybackResult.Failed("Restricted download token unavailable")
            CloudLibraryPlaybackResult.Success("$base/files/$id/download?oauth_token=${encode(token)}",
                info.str("name") ?: file.name, info.str("size")?.toLongOrNull() ?: file.sizeBytes)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { CloudLibraryPlaybackResult.Failed() }
    }
}
