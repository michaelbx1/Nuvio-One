package com.nuvio.tv.core.cloud

import com.nuvio.tv.core.debrid.DebridProviders
import com.nuvio.tv.data.remote.api.RealDebridApi
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class RealDebridCloudLibraryProviderApi @Inject constructor(
    private val api: RealDebridApi
) : CloudLibraryProviderApi {
    override val provider = DebridProviders.RealDebrid

    override suspend fun listItems(apiKey: String): Result<List<CloudLibraryItem>> {
        return try {
            val items = mutableListOf<CloudLibraryItem>()
            for (page in 1..100) {
                val response = api.listTorrents("Bearer $apiKey", page, 100)
                check(response.isSuccessful) { "Real-Debrid list failed (${response.code()})" }
                val rows = response.body().orEmpty()
                for (row in rows) {
                    val id = row.id ?: continue
                    val name = row.filename ?: row.originalFilename ?: continue
                    val files = if (row.status == "downloaded") {
                        val detail = api.getTorrentInfo("Bearer $apiKey", id)
                        val info = detail.body()
                        if (!detail.isSuccessful || info == null) emptyList()
                        else {
                            val selected = info.files.orEmpty().filter { it.selected == 1 }
                            val matched = selected.size == info.links.orEmpty().size
                            selected.mapNotNull { entry ->
                                val fileId = entry.id?.toString() ?: return@mapNotNull null
                                val filename = entry.displayName().takeIf { it.isNotBlank() } ?: return@mapNotNull null
                                CloudLibraryFile(
                                    id = fileId, name = filename, sizeBytes = entry.bytes,
                                    playable = matched && filename.substringAfterLast('.', "").lowercase() in
                                        setOf("mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m2ts", "mpg", "mpeg")
                                )
                            }
                        }
                    } else emptyList()
                    items.add(CloudLibraryItem(
                        providerId = provider.id, providerName = provider.displayName,
                        id = id, type = CloudLibraryItemType.Torrent, name = name,
                        status = row.status, sizeBytes = row.bytes,
                        progressFraction = row.progress?.coerceIn(0, 100)?.div(100f),
                        files = files
                    ))
                }
                if (rows.size < 100) break
            }
            Result.success(items.distinctBy { it.id })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun resolvePlayback(apiKey: String, item: CloudLibraryItem, file: CloudLibraryFile): CloudLibraryPlaybackResult {
        if (!file.playable || item.providerId != provider.id) return CloudLibraryPlaybackResult.NotPlayable
        return try {
            val response = api.getTorrentInfo("Bearer $apiKey", item.id)
            val info = response.body()
            if (!response.isSuccessful || info?.status != "downloaded") return CloudLibraryPlaybackResult.NotPlayable
            val selected = info.files.orEmpty().filter { it.selected == 1 }
            val links = info.links.orEmpty()
            if (selected.size != links.size) return CloudLibraryPlaybackResult.Failed("File links could not be matched safely")
            val index = selected.indexOfFirst { it.id?.toString() == file.id }
            val link = links.getOrNull(index) ?: return CloudLibraryPlaybackResult.NotPlayable
            val resolved = api.unrestrictLink("Bearer $apiKey", link)
            val body = resolved.body()
            val url = body?.download?.takeIf { it.startsWith("https://") }
            if (!resolved.isSuccessful || url == null) return CloudLibraryPlaybackResult.Failed()
            CloudLibraryPlaybackResult.Success(url, body.filename ?: file.name, body.filesize ?: file.sizeBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CloudLibraryPlaybackResult.Failed()
        }
    }
}
