package ru.lavafrai.svogame.score.shop

import com.mojang.logging.LogUtils
import net.minecraft.ChatFormatting
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import ru.lavafrai.svogame.score.items.NetworkAssetIconItem
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object CasinoSessionService {
    private const val PAGE_SIZE = 27
    private val logger = LogUtils.getLogger()
    private val scope = CoroutineScope(SupervisorJob() + NetworkDispatchers.dispatcher)

    private data class Session(
        val playerId: UUID,
        var selectedPage: Int = 0,
        var selectedLootboxId: String? = null,
        var version: Long = 0,
        var lootboxes: List<BackendLootboxService.BackendOwnedLootbox> = emptyList(),
        var detail: BackendLootboxService.BackendLootboxDetail? = null,
    )

    private val sessions = ConcurrentHashMap<UUID, Session>()

    fun open(player: ServerPlayer): CasinoSnapshot {
        val session = Session(player.uuid)
        sessions[player.uuid] = session
        session.version++
        return createLoadingSnapshot(session)
    }

    fun close(playerId: UUID) {
        sessions.remove(playerId)
    }

    fun refreshAsync(player: ServerPlayer, onReady: (CasinoSnapshot) -> Unit) {
        scope.launch {
            val result = BackendLootboxService.getOwnedLootboxes(player)
            player.server.execute {
                val session = sessions[player.uuid] ?: return@execute
                if (result.isFailure) {
                    logger.warn("Failed to load backend lootboxes for player '{}' ({})", player.scoreboardName, player.uuid, result.exceptionOrNull())
                    session.lootboxes = emptyList()
                } else {
                    session.lootboxes = result.getOrThrow()
                }
                session.version++
                onReady(createReadySnapshot(session))
            }
        }
    }

    fun updatePage(player: ServerPlayer, pageIndex: Int): CasinoSnapshot {
        val session = sessions[player.uuid] ?: Session(player.uuid).also { sessions[player.uuid] = it }
        val totalPages = max(1, (session.lootboxes.size + PAGE_SIZE - 1) / PAGE_SIZE)
        session.selectedPage = pageIndex.coerceIn(0, totalPages - 1)
        session.selectedLootboxId = null
        session.detail = null
        session.version++
        return createReadySnapshot(session)
    }

    fun backToList(player: ServerPlayer): CasinoSnapshot {
        val session = sessions[player.uuid] ?: Session(player.uuid).also { sessions[player.uuid] = it }
        session.selectedLootboxId = null
        session.detail = null
        session.version++
        return createReadySnapshot(session)
    }

    fun getOpeningContext(player: ServerPlayer): CasinoOpeningContext? {
        val session = sessions[player.uuid] ?: return null
        val selectedId = session.selectedLootboxId ?: return null
        val lootbox = session.detail?.lootbox ?: session.lootboxes.firstOrNull { it.lootboxId == selectedId } ?: return null
        return CasinoOpeningContext(
            lootbox = lootbox,
            drops = session.detail?.drops.orEmpty(),
        )
    }

    fun selectSlotAsync(player: ServerPlayer, slotIndex: Int, onReady: (CasinoSnapshot) -> Unit): CasinoSnapshot {
        val session = sessions[player.uuid] ?: Session(player.uuid).also { sessions[player.uuid] = it }
        val lootbox = getLootboxForSlot(player, slotIndex) ?: return createReadySnapshot(session)
        session.selectedLootboxId = lootbox.lootboxId
        session.detail = null
        session.version++
        val loadingSnapshot = createLoadingSnapshot(session)

        scope.launch {
            val result = BackendLootboxService.getLootboxDetail(lootbox)
            player.server.execute {
                val currentSession = sessions[player.uuid] ?: return@execute
                if (currentSession.selectedLootboxId != lootbox.lootboxId) {
                    return@execute
                }
                currentSession.detail = result.getOrElse {
                    logger.warn("Failed to load lootbox detail '{}' for player '{}' ({})", lootbox.assetKey, player.scoreboardName, player.uuid, it)
                    BackendLootboxService.BackendLootboxDetail(lootbox, emptyList())
                }
                currentSession.version++
                onReady(createReadySnapshot(currentSession))
            }
        }

        return loadingSnapshot
    }

    private fun getLootboxForSlot(player: ServerPlayer, slotIndex: Int): BackendLootboxService.BackendOwnedLootbox? {
        val session = sessions[player.uuid] ?: return null
        val index = session.selectedPage * PAGE_SIZE + slotIndex
        return session.lootboxes.getOrNull(index)
    }

    private fun createLoadingSnapshot(session: Session): CasinoSnapshot {
        val filler = ItemStack(Items.GRAY_STAINED_GLASS_PANE).apply {
            hoverName = Component.translatable("gui.svoshop.casino.loading").withStyle(ChatFormatting.GRAY)
        }
        return CasinoSnapshot(
            loading = true,
            version = session.version,
            view = if (session.selectedLootboxId == null) CasinoView.LIST else CasinoView.DETAIL,
            selectedPage = session.selectedPage,
            totalEntries = session.lootboxes.size,
            pageEntries = if (session.selectedLootboxId == null) {
                List(PAGE_SIZE) {
                    CasinoLootboxEntrySnapshot(
                        icon = filler.copy(),
                        lootboxId = "",
                        assetKey = "",
                        name = Component.empty(),
                        amount = 0,
                        isOpenable = false,
                    )
                }
            } else {
                List(PAGE_SIZE) { emptyEntry() }
            },
            detail = createDetailSnapshot(session),
        )
    }

    private fun createReadySnapshot(session: Session): CasinoSnapshot {
        val totalPages = max(1, (session.lootboxes.size + PAGE_SIZE - 1) / PAGE_SIZE)
        if (session.selectedPage >= totalPages) {
            session.selectedPage = totalPages - 1
        }
        val start = session.selectedPage * PAGE_SIZE
        val entries = buildList {
            repeat(PAGE_SIZE) { offset ->
                val lootbox = session.lootboxes.getOrNull(start + offset)
                add(if (lootbox == null) emptyEntry() else createEntrySnapshot(lootbox))
            }
        }

        return CasinoSnapshot(
            loading = false,
            version = session.version,
            view = if (session.selectedLootboxId == null) CasinoView.LIST else CasinoView.DETAIL,
            selectedPage = session.selectedPage,
            totalEntries = session.lootboxes.size,
            pageEntries = if (session.selectedLootboxId == null) entries else List(PAGE_SIZE) { emptyEntry() },
            detail = createDetailSnapshot(session),
        )
    }

    private fun createEntrySnapshot(lootbox: BackendLootboxService.BackendOwnedLootbox): CasinoLootboxEntrySnapshot {
        val icon = lootboxIcon(lootbox)
        return CasinoLootboxEntrySnapshot(
            icon = icon,
            lootboxId = lootbox.lootboxId,
            assetKey = lootbox.assetKey,
            name = Component.literal(lootbox.displayName),
            amount = lootbox.amount,
            isOpenable = lootbox.isOpenable,
            countText = lootbox.amount.toString(),
        )
    }

    private fun createDetailSnapshot(session: Session): CasinoLootboxDetailSnapshot? {
        val detail = session.detail
        val fallback = session.lootboxes.firstOrNull { it.lootboxId == session.selectedLootboxId }
        val lootbox = detail?.lootbox ?: fallback ?: return null
        return CasinoLootboxDetailSnapshot(
            icon = lootboxIcon(lootbox),
            lootboxId = lootbox.lootboxId,
            assetKey = lootbox.assetKey,
            name = Component.literal(lootbox.displayName),
            description = Component.literal(lootbox.description?.takeIf { it.isNotBlank() } ?: lootbox.assetKey).withStyle(ChatFormatting.GRAY),
            amount = lootbox.amount,
            drops = detail?.drops.orEmpty().map(::createDropSnapshot),
        )
    }

    private fun createDropSnapshot(drop: BackendLootboxService.BackendLootboxDrop): CasinoLootboxDropSnapshot {
        if (drop.rewardAssetDefinitionId.isBlank()) {
            logger.warn(
                "Creating casino drop snapshot for '{}' without rewardAssetDefinitionId; dynamic icon will use missing texture",
                drop.rewardDisplayName,
            )
        }
        val fallbackId = ForgeRegistries.ITEMS.getKey(Items.PAPER) ?: ResourceLocation("minecraft", "paper")
        val icon = NetworkAssetIconItem.createStack(
            assetId = drop.rewardAssetDefinitionId,
            imageUrl = BackendAssetImageService.getPublicImageUrl(drop.rewardAssetDefinitionId),
            fallbackItemId = fallbackId,
            fallbackName = Component.literal(drop.rewardDisplayName),
            cacheTtlSeconds = SvoShopCommonConfig.backendSnapshot().assetImageRefreshIntervalSeconds,
        )
        icon.hoverName = Component.literal(drop.rewardDisplayName)
        val chance = if (drop.totalWeight > 0L) {
            val percent = drop.weight.toDouble() * 100.0 / drop.totalWeight.toDouble()
            Component.literal(String.format("%.2f%%", percent))
        } else {
            Component.literal("-")
        }
        val amount = drop.amount?.let { Component.literal("x$it") }
            ?: drop.durationSeconds?.let(::formatDuration)
            ?: Component.literal("x1")
        return CasinoLootboxDropSnapshot(
            icon = icon,
            name = Component.literal(drop.rewardDisplayName),
            amountText = amount,
            chanceText = chance,
        )
    }

    private fun lootboxIcon(lootbox: BackendLootboxService.BackendOwnedLootbox): ItemStack {
        val settings = SvoShopCommonConfig.backendSnapshot()
        val fallbackId = ForgeRegistries.ITEMS.getKey(Items.CHEST) ?: ResourceLocation("minecraft", "chest")
        val icon = NetworkAssetIconItem.createStack(
            assetId = lootbox.assetDefinitionId,
            imageUrl = lootbox.imageUrl,
            fallbackItemId = fallbackId,
            fallbackName = Component.literal(lootbox.displayName),
            cacheTtlSeconds = settings.assetImageRefreshIntervalSeconds,
        )
        icon.hoverName = Component.literal(lootbox.displayName)
        applyLore(
            icon,
            buildList {
                lootbox.description?.takeIf { it.isNotBlank() }?.let { add(Component.literal(it).withStyle(ChatFormatting.GRAY)) }
                add(Component.translatable("gui.svoshop.casino.available", lootbox.amount).withStyle(ChatFormatting.GREEN))
            },
        )
        return icon
    }

    private fun applyLore(stack: ItemStack, lines: List<Component>) {
        val displayTag = stack.orCreateTag.getCompound("display").also {
            stack.orCreateTag.put("display", it)
        }
        val loreTag = ListTag()
        lines.forEach { line ->
            loreTag.add(StringTag.valueOf(Component.Serializer.toJson(line)))
        }
        displayTag.put("Lore", loreTag)
    }

    private fun emptyEntry(): CasinoLootboxEntrySnapshot {
        return CasinoLootboxEntrySnapshot(
            icon = ItemStack.EMPTY,
            lootboxId = "",
            assetKey = "",
            name = Component.empty(),
            amount = 0,
            isOpenable = false,
        )
    }

    private fun formatDuration(seconds: Long): Component {
        val safeSeconds = seconds.coerceAtLeast(0L)
        val minute = 60L
        val hour = 60L * minute
        val day = 24L * hour
        val month = 30L * day
        val year = 12L * month

        val key: String
        val value: Long
        when {
            safeSeconds >= year -> {
                key = "gui.svoshop.casino.duration.years"
                value = safeSeconds / year
            }
            safeSeconds >= month -> {
                key = "gui.svoshop.casino.duration.months"
                value = safeSeconds / month
            }
            safeSeconds >= day -> {
                key = "gui.svoshop.casino.duration.days"
                value = safeSeconds / day
            }
            safeSeconds >= hour -> {
                key = "gui.svoshop.casino.duration.hours"
                value = safeSeconds / hour
            }
            safeSeconds >= minute -> {
                key = "gui.svoshop.casino.duration.minutes"
                value = safeSeconds / minute
            }
            else -> {
                key = "gui.svoshop.casino.duration.seconds"
                value = safeSeconds
            }
        }

        return Component.translatable(key, value)
    }

    data class CasinoOpeningContext(
        val lootbox: BackendLootboxService.BackendOwnedLootbox,
        val drops: List<BackendLootboxService.BackendLootboxDrop>,
    )
}
