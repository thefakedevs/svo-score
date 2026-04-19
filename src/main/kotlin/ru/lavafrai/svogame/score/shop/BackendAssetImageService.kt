package ru.lavafrai.svogame.score.shop

import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.text.Charsets.UTF_8

object BackendAssetImageService {
    private val cachedLinks = ConcurrentHashMap<String, CachedImageLink>()

    fun getPublicImageUrl(assetId: String): String? {
        val settings = SvoShopCommonConfig.backendSnapshot()
        if (!settings.isEnabled() || assetId.isBlank()) {
            return null
        }

        val now = Instant.now().toEpochMilli()
        cachedLinks[assetId]?.takeIf { it.expiresAtMillis > now }?.let { return it.url }

        val url = "${settings.baseUrl}/api/assets/${path(assetId)}/image"
        cachedLinks[assetId] = CachedImageLink(
            url = url,
            expiresAtMillis = now + settings.assetImageRefreshIntervalSeconds.coerceAtLeast(10) * 1000L,
        )
        return url
    }

    private fun path(value: String): String = URLEncoder.encode(value, UTF_8).replace("+", "%20")

    private data class CachedImageLink(
        val url: String,
        val expiresAtMillis: Long,
    )
}
