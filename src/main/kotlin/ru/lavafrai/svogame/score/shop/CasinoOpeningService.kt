package ru.lavafrai.svogame.score.shop

import com.mojang.logging.LogUtils
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.projectile.FireworkRocketEntity
import net.minecraft.world.item.FireworkRocketItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.CasinoOpeningClearPacket
import ru.lavafrai.svogame.score.network.packets.CasinoOpeningSnapshotPacket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlinx.coroutines.launch

object CasinoOpeningService {
    private const val SYNC_RADIUS = 64.0
    private const val INITIAL_REEL_SIZE = 36
    private const val BACKEND_FEED_SIZE = 48
    private const val WAIT_MIN_MILLIS = 1_500L
    private const val STOP_DURATION_MILLIS = 5_500L
    private const val REVEAL_DURATION_MILLIS = 3_000L
    private const val FADE_DURATION_MILLIS = 1_500L
    private const val FINAL_REEL_SIZE = 48
    private const val SYNC_INTERVAL_MILLIS = 1_000L
    private val logger = LogUtils.getLogger()
    private val sessions = ConcurrentHashMap<CasinoBlockKey, OpeningSession>()

    fun isOpening(level: ServerLevel, pos: BlockPos): Boolean {
        return sessions.containsKey(CasinoBlockKey(level.dimension().location(), pos.immutable()))
    }

    fun startOpening(
        player: ServerPlayer,
        level: ServerLevel,
        pos: BlockPos,
        lootbox: BackendLootboxService.BackendOwnedLootbox,
        knownDrops: List<BackendLootboxService.BackendLootboxDrop>,
    ): Boolean {
        val key = CasinoBlockKey(level.dimension().location(), pos.immutable())
        val now = System.currentTimeMillis()
        val initialReel = initialReel(lootbox, knownDrops)
        val session = OpeningSession(
            key = key,
            openerId = player.uuid,
            openerName = player.displayName.copy(),
            startedAtMillis = now,
            resultAtMillis = 0L,
            revealAtMillis = 0L,
            fadeAtMillis = 0L,
            endsAtMillis = 0L,
            version = 1L,
            phase = CasinoOpeningPhase.SPINNING,
            reelItems = initialReel,
            winnerIndex = -1,
            result = null,
            lastSyncMillis = 0L,
        )
        if (sessions.putIfAbsent(key, session) != null) {
            player.displayClientMessage(Component.literal("Casino is already opening a case.").withStyle(ChatFormatting.RED), true)
            return false
        }

        player.closeContainer()
        broadcast(level.server, session)

        NetworkDispatchers.scope.launch {
            val openResult = BackendLootboxService.openLootbox(player, lootbox.assetKey, BACKEND_FEED_SIZE)
            player.server.execute {
                val current = sessions[key] ?: return@execute
                if (openResult.isFailure) {
                    logger.warn("Failed to open lootbox '{}' for '{}'", lootbox.assetKey, player.scoreboardName, openResult.exceptionOrNull())
                    sessions.remove(key)
                    sendClear(level.server, current)
                    player.displayClientMessage(
                        Component.literal("Failed to open lootbox: ${openResult.exceptionOrNull()?.message ?: "unknown error"}").withStyle(ChatFormatting.RED),
                        false,
                    )
                    return@execute
                }

                applyResult(level.server, current, openResult.getOrThrow())
            }
        }

        return true
    }

    fun tick(server: MinecraftServer) {
        val now = System.currentTimeMillis()
        sessions.values.toList().forEach { session ->
            when {
                session.endsAtMillis > 0L && now >= session.endsAtMillis -> {
                    sessions.remove(session.key)
                    sendClear(server, session)
                }
                session.fadeAtMillis > 0L && now >= session.fadeAtMillis && session.phase != CasinoOpeningPhase.FADING -> {
                    session.phase = CasinoOpeningPhase.FADING
                    session.version++
                    broadcast(server, session)
                }
                session.revealAtMillis > 0L && now >= session.revealAtMillis && session.phase != CasinoOpeningPhase.REVEAL && session.phase != CasinoOpeningPhase.FADING -> {
                    session.phase = CasinoOpeningPhase.REVEAL
                    session.version++
                    spawnFireworks(server, session)
                    broadcast(server, session)
                }
            }
            syncNearby(server, session, now)
        }
    }

    private fun applyResult(server: MinecraftServer, session: OpeningSession, result: BackendLootboxService.BackendOpenResult) {
        val now = System.currentTimeMillis()
        val resultAt = max(now, session.startedAtMillis + WAIT_MIN_MILLIS)
        val revealAt = resultAt + STOP_DURATION_MILLIS
        val fadeAt = revealAt + REVEAL_DURATION_MILLIS
        val endsAt = fadeAt + FADE_DURATION_MILLIS
        val reel = finalReel(result)

        session.resultAtMillis = resultAt
        session.revealAtMillis = revealAt
        session.fadeAtMillis = fadeAt
        session.endsAtMillis = endsAt
        session.phase = CasinoOpeningPhase.STOPPING
        session.reelItems = reel
        session.winnerIndex = result.winnerIndex.coerceIn(0, reel.lastIndex)
        session.result = resultDisplay(result)
        session.version++

        broadcast(server, session)
    }

    private fun initialReel(
        lootbox: BackendLootboxService.BackendOwnedLootbox,
        drops: List<BackendLootboxService.BackendLootboxDrop>,
    ): List<CasinoOpeningReelItem> {
        val source = drops
            .takeIf { it.isNotEmpty() }
            ?.map { drop ->
                val name = Component.literal(drop.rewardDisplayName)
                CasinoOpeningReelItem(
                icon = BackendLootboxService.rewardIcon(drop.rewardAssetKey, drop.rewardDisplayName, drop.rewardAssetDefinitionId),
                    name = name,
                )
            }
            ?: listOf(CasinoOpeningReelItem(BackendLootboxService.rewardIcon(lootbox.assetKey, lootbox.displayName), Component.literal(lootbox.displayName)))

        return List(INITIAL_REEL_SIZE) { index -> source[index % source.size] }
    }

    private fun finalReel(result: BackendLootboxService.BackendOpenResult): List<CasinoOpeningReelItem> {
        val source = result.feed.takeIf { it.isNotEmpty() } ?: listOf(result.selectedReward)
        val feed = source.map { reward ->
            CasinoOpeningReelItem(
                icon = BackendLootboxService.rewardIcon(reward.assetKey, reward.displayName),
                name = Component.literal(reward.displayName),
            )
        }.toMutableList()

        while (feed.size < FINAL_REEL_SIZE) {
            val next = source[feed.size % source.size]
            feed += CasinoOpeningReelItem(
                icon = BackendLootboxService.rewardIcon(next.assetKey, next.displayName),
                name = Component.literal(next.displayName),
            )
        }

        val winnerIndex = result.winnerIndex.coerceIn(0, feed.lastIndex)
        feed[winnerIndex] = CasinoOpeningReelItem(
            icon = BackendLootboxService.rewardIcon(result.selectedReward.assetKey, result.selectedReward.displayName),
            name = Component.literal(result.selectedReward.displayName),
        )
        return feed
    }

    private fun resultDisplay(result: BackendLootboxService.BackendOpenResult): CasinoOpeningResultDisplay {
        val selected = result.selectedReward
        val granted = result.reward
        val duplicateText = if (result.wasCompensated) {
            Component.literal("Duplicate reward").withStyle(ChatFormatting.YELLOW)
        } else {
            null
        }
        val compensationText = if (result.wasCompensated) {
            Component.literal("Compensation: ${granted.displayName}${granted.amount?.let { " x$it" } ?: ""}").withStyle(ChatFormatting.GREEN)
        } else {
            null
        }
        return CasinoOpeningResultDisplay(
            icon = BackendLootboxService.rewardIcon(selected.assetKey, selected.displayName),
            name = Component.literal(selected.displayName),
            duplicateText = duplicateText,
            compensationText = compensationText,
        )
    }

    private fun broadcast(server: MinecraftServer, session: OpeningSession) {
        val level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, session.key.dimension)) ?: return
        val snapshot = session.snapshot()
        nearbyPlayers(level, session.key.pos).forEach { player ->
            SvoShopNetwork.sendToPlayer(player, CasinoOpeningSnapshotPacket(snapshot))
        }
    }

    private fun syncNearby(server: MinecraftServer, session: OpeningSession, now: Long) {
        if (now - session.lastSyncMillis < SYNC_INTERVAL_MILLIS) {
            return
        }
        session.lastSyncMillis = now
        broadcast(server, session)
    }

    private fun sendClear(server: MinecraftServer, session: OpeningSession) {
        val level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, session.key.dimension)) ?: return
        nearbyPlayers(level, session.key.pos).forEach { player ->
            SvoShopNetwork.sendToPlayer(player, CasinoOpeningClearPacket(session.key.dimension, session.key.pos))
        }
    }

    private fun nearbyPlayers(level: ServerLevel, pos: BlockPos): List<ServerPlayer> {
        val center = pos.center
        return level.players().filter { player -> player.position().distanceTo(center) <= SYNC_RADIUS }
    }

    private fun spawnFireworks(server: MinecraftServer, session: OpeningSession) {
        val level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, session.key.dimension)) ?: return
        repeat(3) { index ->
            val stack = ItemStack(Items.FIREWORK_ROCKET)
            val fireworks = CompoundTag()
            fireworks.putByte("Flight", 1)
            val explosions = ListTag()
            val explosion = CompoundTag()
            explosion.putByte("Type", FireworkRocketItem.Shape.BURST.id.toByte())
            explosion.putIntArray("Colors", intArrayOf(0x45A5FF, 0xFFD44A, 0x72FF8A))
            explosion.putBoolean("Flicker", true)
            explosions.add(explosion)
            fireworks.put("Explosions", explosions)
            stack.orCreateTag.put("Fireworks", fireworks)

            val x = session.key.pos.x + 0.5 + (index - 1) * 0.35
            val y = session.key.pos.y + 1.9
            val z = session.key.pos.z + 0.5
            level.addFreshEntity(FireworkRocketEntity(level, x, y, z, stack))
        }
    }

    private data class CasinoBlockKey(
        val dimension: ResourceLocation,
        val pos: BlockPos,
    )

    private data class OpeningSession(
        val key: CasinoBlockKey,
        val openerId: UUID,
        val openerName: Component,
        val startedAtMillis: Long,
        var resultAtMillis: Long,
        var revealAtMillis: Long,
        var fadeAtMillis: Long,
        var endsAtMillis: Long,
        var version: Long,
        var phase: CasinoOpeningPhase,
        var reelItems: List<CasinoOpeningReelItem>,
        var winnerIndex: Int,
        var result: CasinoOpeningResultDisplay?,
        var lastSyncMillis: Long,
    ) {
        fun snapshot(): CasinoOpeningSnapshot {
            return CasinoOpeningSnapshot(
                dimension = key.dimension,
                pos = key.pos,
                version = version,
                phase = phase,
                openerName = openerName,
                serverTimeMillis = System.currentTimeMillis(),
                startedAtMillis = startedAtMillis,
                resultAtMillis = resultAtMillis,
                revealAtMillis = revealAtMillis,
                fadeAtMillis = fadeAtMillis,
                endsAtMillis = endsAtMillis,
                reelItems = reelItems,
                winnerIndex = winnerIndex,
                result = result,
            )
        }
    }
}
