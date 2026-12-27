package ru.lavafrai.svogame.score.client

import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceLocation
import net.minecraft.Util
import ru.lavafrai.svogame.score.shop.CasinoOpeningSnapshot
import java.util.concurrent.ConcurrentHashMap

object CasinoOpeningClientState {
    private val openings = ConcurrentHashMap<CasinoOpeningKey, ClientOpening>()

    fun applySnapshot(snapshot: CasinoOpeningSnapshot) {
        val receivedAt = Util.getMillis()
        val key = CasinoOpeningKey(snapshot.dimension, snapshot.pos)
        val existing = openings[key]
        if (existing != null && existing.snapshot.version > snapshot.version) {
            return
        }
        openings[key] = ClientOpening(
            snapshot = snapshot,
            serverClientDeltaMillis = snapshot.serverTimeMillis - receivedAt,
        )
        snapshot.reelItems.forEach { ClientAssetIconCache.prefetch(it.icon) }
        snapshot.result?.let { ClientAssetIconCache.prefetch(it.icon) }
    }

    fun clear(dimension: ResourceLocation, pos: BlockPos) {
        openings.remove(CasinoOpeningKey(dimension, pos))
    }

    fun get(dimension: ResourceLocation, pos: BlockPos): ClientOpening? {
        val key = CasinoOpeningKey(dimension, pos)
        val opening = openings[key] ?: return null
        val now = Util.getMillis()
        val serverNow = opening.estimatedServerNow(now)
        if (opening.snapshot.endsAtMillis > 0L && serverNow > opening.snapshot.endsAtMillis + 1_000L) {
            openings.remove(key)
            return null
        }
        return opening
    }

    fun active(): List<ClientOpening> {
        val now = Util.getMillis()
        return openings.entries.mapNotNull { (key, opening) ->
            val serverNow = opening.estimatedServerNow(now)
            if (opening.snapshot.endsAtMillis > 0L && serverNow > opening.snapshot.endsAtMillis + 1_000L) {
                openings.remove(key)
                null
            } else {
                opening
            }
        }
    }
}

data class ClientOpening(
    val snapshot: CasinoOpeningSnapshot,
    val serverClientDeltaMillis: Long,
) {
    fun estimatedServerNow(clientNowMillis: Long = Util.getMillis()): Long = clientNowMillis + serverClientDeltaMillis
}

data class CasinoOpeningKey(
    val dimension: ResourceLocation,
    val pos: BlockPos,
)
