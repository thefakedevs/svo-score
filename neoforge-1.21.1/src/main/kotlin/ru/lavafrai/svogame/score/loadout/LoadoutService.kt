package ru.lavafrai.svogame.score.loadout

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import ru.lavafrai.svogame.gameMod.shared.api.SvoTeamAssignment
import ru.lavafrai.svogame.gameMod.shared.api.SvoTeamResolver
import ru.lavafrai.svogame.gameMod.shared.runtime.MatchRuntimeAccess
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopTab
import ru.lavafrai.svogame.score.economy.ShopTabPlacement
import ru.lavafrai.svogame.score.gui.ShopTransactionResult
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.RespawnLoadoutPacket
import ru.lavafrai.svogame.shared.models.match.GameModeIds
import java.util.UUID

/** One outstanding quote per player. Menu actions require the real shop, spawn offers expire on use. */
internal object LoadoutService {
    const val OFFER_TICKS = 20 * 60
    private data class Quote(
        val player: ServerPlayer,
        val menu: SvoShopMenu?,
        val view: LoadoutView,
        val inventory: InventoryKit?,
        val side: SvoTeamAssignment = SvoTeamResolver.resolve(player),
        val level: net.minecraft.server.level.ServerLevel = player.serverLevel(),
        val position: Vec3 = player.position(),
        val tick: Int = player.server.tickCount,
        val revision: Long = ShopConfigManager.catalogRevision,
        val match: UUID? = MatchRuntimeAccess.currentOrNull()?.getOngoingGameOrNull()?.gameId,
    )
    private val pending = mutableMapOf<UUID, Quote>()

    fun close(id: UUID) { pending.remove(id) }
    fun clear() { pending.clear() }

    fun withTab(player: ServerPlayer, tabs: List<ShopTab>): List<ShopTab> {
        if (SvoTeamResolver.resolve(player).observer ||
            tabs.none { it.products.any(LoadoutHistory::supports) }) return tabs
        return tabs + ShopTab(LOADOUT_TAB, ItemStack(Items.BOOK), Component.translatable("gui.svoshop.loadout.tab"),
            emptyList(), emptyList(), ShopTabPlacement.RIGHT)
    }

    private fun canOffer(player: ServerPlayer): Boolean {
        if (!SvoShopMod.serverEnabled || !SvoShopCommonConfig.offerLoadoutsOnRespawn.get()) return false
        if (!player.isAlive || player.isRemoved || player.isSpectator || player.containerMenu !== player.inventoryMenu)
            return false
        val side = SvoTeamResolver.resolve(player)
        if (side.observer) return false
        val runtime = MatchRuntimeAccess.currentOrNull() ?: return true
        val game = runtime.getOngoingGameOrNull() ?: return false
        return side.teamId != null && game.result == null &&
            (game.modeId == GameModeIds.TRIGGER || game.modeId == GameModeIds.CTF)
    }

    fun onRespawn(player: ServerPlayer) {
        close(player.uuid)
        LoadoutHistory.nextLife(player)
        if (!canOffer(player) || player.server.playerList.getPlayer(player.uuid) !== player) return
        val view = createView(player, null)
        if (view.saved.status != LoadoutStatus.READY && view.last.status != LoadoutStatus.READY) {
            close(player.uuid)
            return
        }
        val balance = PlayerBalanceManager.get(player.serverLevel()).getBalance(player.uuid)
        SvoShopNetwork.sendToPlayer(player, RespawnLoadoutPacket(view, balance))
    }

    fun shopView(player: ServerPlayer): LoadoutView? {
        val menu = player.containerMenu as? SvoShopMenu ?: return null
        return createView(player, menu)
    }

    fun inventoryUpdate(player: ServerPlayer, menu: SvoShopMenu): LoadoutView? {
        val quote = pending[player.uuid] ?: return null
        if (quote.menu !== menu) return null
        val current = LoadoutCatalog.get().capture(player)
        if (current == quote.inventory) return null
        return createView(player, menu, current)
    }

    private fun createView(player: ServerPlayer, menu: SvoShopMenu?,
                           inventory: InventoryKit? = menu?.let { LoadoutCatalog.get().capture(player) }): LoadoutView {
        val catalog = LoadoutCatalog.get()
        val saved = catalog.resolve(player, LoadoutHistory.saved(player))
        val last = catalog.resolve(player, LoadoutHistory.last(player))
        val current = inventory?.lines.orEmpty()
        val view = LoadoutView(
            UUID.randomUUID(),
            saved.offer,
            if (saved.offer.status == last.offer.status && saved.sameDelivery(last))
                LoadoutOffer(LoadoutStatus.DUPLICATE) else last.offer,
            if (current.isNotEmpty() && current == saved.lines) LoadoutOffer(LoadoutStatus.DUPLICATE)
            else catalog.resolve(player, current, forSave = true).offer.copy(skipped = inventory?.skipped == true),
        )
        pending[player.uuid] = Quote(player, menu, view, inventory)
        return view
    }

    fun handle(player: ServerPlayer, token: UUID, action: LoadoutAction) {
        val quote = pending[player.uuid] ?: return
        if (quote.view.token != token || player !== quote.player) return
        pending.remove(player.uuid)
        if (action == LoadoutAction.DISMISS) return
        val menu = quote.menu
        if (menu != null) {
            if (player.containerMenu === menu) menu.handleLoadout { transact(quote, action) }
            return
        }
        if (action != LoadoutAction.BUY_LAST && action != LoadoutAction.BUY_SAVED) return
        val result = transact(quote, action)
        val key = when (result) {
            ShopTransactionResult.Success -> "gui.svoshop.loadout.bought"
            ShopTransactionResult.NotEnoughMoney -> "gui.svoshop.shop.transaction.not_enough_money"
            ShopTransactionResult.NoSpace -> "gui.svoshop.shop.transaction.no_space"
            ShopTransactionResult.PermissionDenied -> "gui.svoshop.loadout.expired"
            is ShopTransactionResult.GenericFailure -> result.translationKey
            else -> "gui.svoshop.shop.transaction.kit_unavailable"
        }
        player.displayClientMessage(Component.translatable(key).withStyle(
            if (result == ShopTransactionResult.Success) ChatFormatting.GREEN else ChatFormatting.RED), true)
    }

    private fun transact(quote: Quote, action: LoadoutAction): ShopTransactionResult {
        val player = quote.player
        val denied = ShopTransactionResult.PermissionDenied
        if (!SvoShopMod.serverEnabled || player.isRemoved || !player.isAlive || player.isSpectator ||
            player.serverLevel() !== quote.level || quote.revision != ShopConfigManager.catalogRevision ||
            quote.side.observer || SvoTeamResolver.resolve(player) != quote.side ||
            quote.match != MatchRuntimeAccess.currentOrNull()?.getOngoingGameOrNull()?.gameId) return denied
        if (quote.menu == null && (!canOffer(player) || player.server.tickCount - quote.tick > OFFER_TICKS ||
                player.position().distanceToSqr(quote.position) > 25.0)) return denied

        val catalog = LoadoutCatalog.get()
        val view = quote.view
        val lines = when (action) {
            LoadoutAction.BUY_SAVED -> LoadoutHistory.saved(player)
            LoadoutAction.BUY_LAST -> LoadoutHistory.last(player)
            LoadoutAction.SAVE, LoadoutAction.REPLACE -> {
                if (quote.menu == null || view.hasSaved != (action == LoadoutAction.REPLACE) ||
                    view.current.status != LoadoutStatus.READY) return denied
                // A short summary is insufficient: a slot or an unlisted fifth item could have changed.
                val current = catalog.capture(player)
                if (current != quote.inventory) return ShopTransactionResult.GenericFailure("gui.svoshop.loadout.changed")
                return if (LoadoutHistory.save(player, current.lines)) ShopTransactionResult.Success
                    else ShopTransactionResult.GenericFailure("gui.svoshop.loadout.save_failed")
            }
            LoadoutAction.DISMISS -> return denied
        }
        val expected = if (action == LoadoutAction.BUY_SAVED) view.saved else view.last
        if (expected.status != LoadoutStatus.READY) return denied
        val order = catalog.resolve(player, lines)
        if (order.offer != expected) return denied
        return LoadoutPurchase.buy(player, order)
    }
}
