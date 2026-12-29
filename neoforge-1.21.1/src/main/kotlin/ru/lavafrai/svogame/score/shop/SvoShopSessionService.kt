package ru.lavafrai.svogame.score.shop

import com.mojang.logging.LogUtils
import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ItemLore
import ru.lavafrai.svogame.score.economy.LifePurchaseLimits
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopProduct
import ru.lavafrai.svogame.score.economy.ShopTab
import ru.lavafrai.svogame.score.loadout.LOADOUT_TAB
import ru.lavafrai.svogame.score.loadout.LoadoutService
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SvoShopSessionService {
    private val logger = LogUtils.getLogger()
    private val scope = CoroutineScope(SupervisorJob() + NetworkDispatchers.dispatcher)

    private data class Session(
        val playerId: UUID,
        var selectedTab: Int = 0,
        var selectedPage: Int = 0,
        var version: Long = 0,
        var tabs: List<ShopTab> = emptyList(),
    )

    private val sessions = ConcurrentHashMap<UUID, Session>()

    fun open(player: ServerPlayer): SvoShopSnapshot {
        LoadoutService.close(player.uuid)
        val session = Session(player.uuid)
        sessions[player.uuid] = session
        session.version++
        return createLoadingSnapshot(player, session, keepTabs = false)
    }

    fun close(playerId: UUID) {
        LoadoutService.close(playerId)
        sessions.remove(playerId)
    }

    fun hasOpenSession(playerId: UUID): Boolean = sessions.containsKey(playerId)

    fun updateView(player: ServerPlayer, tabIndex: Int, pageIndex: Int): SvoShopSnapshot {
        LoadoutService.close(player.uuid)
        val session = sessions[player.uuid] ?: Session(player.uuid).also { sessions[player.uuid] = it }
        session.selectedTab = tabIndex.takeIf { it in session.tabs.indices } ?: 0
        val size = session.tabs.getOrNull(session.selectedTab)?.products?.size ?: 0
        session.selectedPage = pageIndex.coerceIn(0, shopPageCount(size) - 1)
        session.version++
        return createLoadingSnapshot(player, session, keepTabs = true)
    }

    fun refreshAsync(
        player: ServerPlayer,
        onFinished: () -> Unit = {},
        onReady: (SvoShopSnapshot) -> Unit,
    ) {
        val session = sessions[player.uuid] ?: return
        val version = ++session.version
        scope.launch {
            val tabsResult = runCatching {
                ShopConfigManager.getTabs(player)
            }
            player.server.execute {
                try {
                    if (sessions[player.uuid] !== session || session.version != version) return@execute
                    val snapshot = if (tabsResult.isSuccess) {
                        applyTabsAndCreateSnapshot(player, session, tabsResult.getOrThrow())
                    } else {
                        logger.warn(
                            "Failed to refresh SvoShop tabs for player '{}' ({})",
                            player.scoreboardName,
                            player.uuid,
                            tabsResult.exceptionOrNull(),
                        )
                        session.version++
                        createReadySnapshot(player, session)
                    }
                    onReady(snapshot)
                } finally {
                    // A newer page/reward refresh can supersede this snapshot. Always release
                    // the original menu's transaction lock, even when its data is discarded.
                    onFinished()
                }
            }
        }
    }

    suspend fun refreshSuspending(player: ServerPlayer): SvoShopSnapshot {
        val session = sessions[player.uuid] ?: Session(player.uuid).also { sessions[player.uuid] = it }
        val tabs = runCatching {
            withContext(NetworkDispatchers.dispatcher) {
                ShopConfigManager.getTabs(player)
            }
        }.getOrElse { error ->
            logger.warn(
                "Failed to refresh SvoShop tabs for player '{}' ({})",
                player.scoreboardName,
                player.uuid,
                error,
            )
            return createReadySnapshot(player, session)
        }
        return applyTabsAndCreateSnapshot(player, session, tabs)
    }

    private fun applyTabsAndCreateSnapshot(player: ServerPlayer, session: Session, tabs: List<ShopTab>): SvoShopSnapshot {
        session.tabs = LoadoutService.withTab(player, tabs)
        if (session.selectedTab !in session.tabs.indices) {
            session.selectedTab = 0
            session.selectedPage = 0
        }

        val selectedProducts = session.tabs.getOrNull(session.selectedTab)?.products.orEmpty()
        val totalPages = shopPageCount(selectedProducts.size)
        if (session.selectedPage >= totalPages) {
            session.selectedPage = totalPages - 1
        }

        session.version++
        return createReadySnapshot(player, session)
    }

    fun refreshIfOpen(player: ServerPlayer): SvoShopSnapshot? {
        if (!hasOpenSession(player.uuid)) {
            return null
        }
        val session = sessions[player.uuid] ?: return null
        session.version++
        return createLoadingSnapshot(player, session, keepTabs = true)
    }

    fun refreshAllAsync(players: Iterable<ServerPlayer>, onReady: (ServerPlayer, SvoShopSnapshot) -> Unit) {
        players.forEach { player ->
            if (hasOpenSession(player.uuid)) {
                refreshAsync(player) { snapshot -> onReady(player, snapshot) }
            }
        }
    }

    fun getProductForSlot(player: ServerPlayer, slotIndex: Int): ShopProduct? {
        val session = sessions[player.uuid] ?: return null
        val tab = session.tabs.getOrNull(session.selectedTab) ?: return null
        // A cached view can outlive a team assignment until death closes the menu.
        if (!ShopConfigManager.checkFilters(player, tab.filters)) return null
        val productIndex = session.selectedPage * SHOP_PAGE_SIZE + slotIndex
        return tab.products.getOrNull(productIndex)
    }

    private fun createLoadingSnapshot(player: ServerPlayer, session: Session, keepTabs: Boolean): SvoShopSnapshot {
        val filler = buildLoadingFiller()
        val tabs = if (keepTabs) {
            session.tabs.map { tab ->
                SvoShopTabSnapshot(
                    id = tab.id,
                    name = tab.name,
                    icon = tab.icon.copy(),
                    totalEntries = tab.products.size,
                    placement = tab.placement,
                )
            }
        } else {
            emptyList()
        }
        return SvoShopSnapshot(
            loading = true,
            version = session.version,
            selectedTab = session.selectedTab,
            selectedPage = session.selectedPage,
            balance = currentBalance(player),
            tabs = tabs,
            pageEntries = List(SHOP_PAGE_SIZE) { SvoShopEntrySnapshot(filler.copy()) },
        )
    }

    private fun createReadySnapshot(player: ServerPlayer, session: Session): SvoShopSnapshot {
        val tabs = session.tabs.map { tab ->
            SvoShopTabSnapshot(
                id = tab.id,
                name = tab.name,
                icon = tab.icon.copy(),
                totalEntries = tab.products.size,
                placement = tab.placement,
            )
        }

        val products = session.tabs.getOrNull(session.selectedTab)?.products.orEmpty()
        val start = session.selectedPage * SHOP_PAGE_SIZE
        val pageEntries = buildList {
            repeat(SHOP_PAGE_SIZE) { offset ->
                val product = products.getOrNull(start + offset)
                add(
                    if (product == null) {
                        SvoShopEntrySnapshot(ItemStack.EMPTY)
                    } else {
                        productEntry(player, product)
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
            loadouts = if (tabs.getOrNull(session.selectedTab)?.id == LOADOUT_TAB)
                LoadoutService.shopView(player) else null,
        )
    }

    private fun productEntry(player: ServerPlayer, product: ShopProduct): SvoShopEntrySnapshot {
        val icon = product.display.icon.copy()
        if (!product.oncePerLife) return SvoShopEntrySnapshot(icon, product.display.countText)

        val claimed = LifePurchaseLimits.claimed(player, product)
        val status = if (claimed) {
            Component.translatable(LifePurchaseLimits.CLAIMED).withStyle(ChatFormatting.RED)
        } else {
            Component.translatable("gui.svoshop.shop.once_per_life").withStyle(ChatFormatting.YELLOW)
        }
        val lines = icon.get(DataComponents.LORE)?.lines().orEmpty()
        icon.set(DataComponents.LORE, ItemLore(lines + status))
        return SvoShopEntrySnapshot(icon, if (claimed) "×" else product.display.countText)
    }

    private fun currentBalance(player: ServerPlayer): Int {
        return PlayerBalanceManager.get(player.level() as ServerLevel).getBalance(player.uuid)
    }

    private fun buildLoadingFiller(): ItemStack {
        return ItemStack(Items.GRAY_STAINED_GLASS_PANE).apply {
            set(DataComponents.CUSTOM_NAME, Component.translatable("gui.svoshop.shop.loading")
                .withStyle(ChatFormatting.GRAY))
        }
    }
}
