package com.nuvio.tv.core.debrid

import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EasyDebridDirectDebridResolver @Inject constructor(
    private val dataStore: DebridSettingsDataStore
) {
    suspend fun resolve(stream: Stream): DirectDebridResolveResult {
        val resolve = stream.clientResolve ?: return DirectDebridResolveResult.Stale
        val settings = dataStore.settings.first()
        if (settings.activeResolverProviderId != DebridProviders.EASY_DEBRID_ID) return DirectDebridResolveResult.Stale
        val key = settings.easyDebridApiKey.trim()
        if (key.isBlank()) return DirectDebridResolveResult.MissingApiKey
        val source = resolve.magnetUri?.takeIf { it.isNotBlank() } ?: resolve.infoHash
            ?.takeIf { it.matches(Regex("[a-fA-F0-9]{40}|[A-Za-z2-7]{32}")) }
            ?.let { "magnet:?xt=urn:btih:$it" }
            ?: return DirectDebridResolveResult.Stale
        return EasyDebridAccountClient.resolveSource(key, source)
    }
}
