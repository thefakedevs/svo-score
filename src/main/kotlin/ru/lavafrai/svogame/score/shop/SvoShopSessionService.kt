package ru.lavafrai.svogame.score.shop

import com.mojang.logging.LogUtils
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopProduct
import ru.lavafrai.svogame.score.economy.ShopTab
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

object SvoShopSessionService {
    private const val PAGE_SIZE = 27
    private val logger = LogUtils.getLogger()

    private data class Session(
        val playerId: UUID,
        var selectedTab: Int = 0,
        var selectedPage: Int = 0,
        var version: Long = 0,
        var tabs: List<ShopTab> = emptyList(),
    )

    private val sessions = ConcurrentHashMap<UUID, Session>()

    fun open(player: ServerPlayer): SvoShopSnapshot {
        val session = Session(player.uuid)
        sessions[player.uuid] = session
        session.version++
        logger.info("SvoShop open session for {} ({})", player.scoreboardName, player.uuid)
        return createLoadingSnapshot(player, session)
    }

    fun close(playerId: UUID) {
        sessions.remove(playerId)
    }

    fun hasOpenSession(playerId: UUID): Boolean = sessions.containsKey(playerId)

    fun updateView(player: ServerPlayer, tabIndex: Int, pageIndex: Int): SvoShopSnapshot {
        val session = sessions[player.uuid] ?: Session(player.uuid).also { sessions[player.uuid] = it }
        session.selectedTab = tabIndex
        session.selectedPage = pageIndex
        return refresh(player)
    }

    fun refresh(player: ServerPlayer): SvoShopSnapshot {
        val session = sessions[player.uuid] ?: Session(player.uuid).also { sessions[player.uuid] = it }
        session.tabs = ShopConfigManager.getTabs(player)

        if (session.selectedTab !in session.tabs.indices) {
            session.selectedTab = 0
            session.selectedPage = 0
        }

        val selectedProducts = session.tabs.getOrNull(session.selectedTab)?.products.orEmpty()
        val totalPages = max(1, (selectedProducts.size + PAGE_SIZE - 1) / PAGE_SIZE)
        if (session.selectedPage >= totalPages) {
            session.selectedPage = totalPages - 1
        }

        session.version++
        val snapshot = createReadySnapshot(player, session)
        logger.info(
            "SvoShop refresh for {}: version={}, tabs={}, pageEntries={}",
            player.scoreboardName,
            snapshot.version,
            snapshot.tabs.size,
            summarizeEntries(snapshot)
        )
        return snapshot
    }

    fun refreshIfOpen(player: ServerPlayer): SvoShopSnapshot? {
        if (!hasOpenSession(player.uuid)) {
            return null
        }
        return refresh(player)
    }

    fun refreshAll(players: Iterable<ServerPlayer>): List<Pair<ServerPlayer, SvoShopSnapshot>> {
        return players.mapNotNull { player ->
            refreshIfOpen(player)?.let { snapshot -> player to snapshot }
        }
    }

    fun getProductForSlot(player: ServerPlayer, slotIndex: Int): ShopProduct? {
        val session = sessions[player.uuid] ?: return null
        val tab = session.tabs.getOrNull(session.selectedTab) ?: return null
        val productIndex = session.selectedPage * PAGE_SIZE + slotIndex
        return tab.products.getOrNull(productIndex)
    }

    private fun createLoadingSnapshot(player: ServerPlayer, session: Session): SvoShopSnapshot {
        val filler = buildLoadingFiller()
        return SvoShopSnapshot(
            loading = true,
            version = session.version,
            selectedTab = session.selectedTab,
            selectedPage = session.selectedPage,
            balance = currentBalance(player),
            tabs = emptyList(),
            pageEntries = List(PAGE_SIZE) { SvoShopEntrySnapshot(filler.copy()) },
        )
    }

    private fun createReadySnapshot(player: ServerPlayer, session: Session): SvoShopSnapshot {
        val tabs = session.tabs.map { tab ->
            SvoShopTabSnapshot(
                id = tab.id,
                name = tab.name,
                icon = tab.icon.copy(),
                totalEntries = tab.products.size,
            )
        }

        val products = session.tabs.getOrNull(session.selectedTab)?.products.orEmpty()
        val start = session.selectedPage * PAGE_SIZE
        val pageEntries = buildList {
            repeat(PAGE_SIZE) { offset ->
                val product = products.getOrNull(start + offset)
                add(
                    if (product == null) {
                        SvoShopEntrySnapshot(ItemStack.EMPTY)
                    } else {
                        SvoShopEntrySnapshot(
                            icon = product.display.icon.copy(),
                            countText = product.display.countText,
                        )
                    }
                )
            }
        }

        return SvoShopSnapshot(
            loading = false,
            version = session.version,
            selectedTab = session.selectedTab,
            selectedPage = session.selectedPage,
            balance = currentBalance(player),
            tabs = tabs,
            pageEntries = pageEntries,
        )
    }

    private fun currentBalance(player: ServerPlayer): Int {
        return PlayerBalanceManager.get(player.level() as ServerLevel).getBalance(player.uuid)
    }

    private fun buildLoadingFiller(): ItemStack {
        return ItemStack(Items.GRAY_STAINED_GLASS_PANE).apply {
            hoverName = Component.translatable("gui.svoshop.shop.loading")
                .withStyle(ChatFormatting.GRAY)
        }
    }

    private fun summarizeEntries(snapshot: SvoShopSnapshot): String {
        return snapshot.pageEntries
            .take(6)
            .joinToString(prefix = "[", postfix = if (snapshot.pageEntries.size > 6) ", ...]" else "]") { entry ->
                val itemId = entry.icon.item.toString()
                val itemCount = entry.icon.count
                val customCount = entry.countText ?: "-"
                "$itemId x$itemCount badge=$customCount empty=${entry.icon.isEmpty}"
            }
    }
}
