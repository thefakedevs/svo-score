package ru.lavafrai.svogame.score.gui

import com.mojang.logging.LogUtils
import net.minecraft.core.BlockPos
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ClickType
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.items.IItemHandler
import net.neoforged.neoforge.items.ItemStackHandler
import net.neoforged.neoforge.items.SlotItemHandler
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.economy.ShopTransactionService
import ru.lavafrai.svogame.score.loadout.LOADOUT_TAB
import ru.lavafrai.svogame.score.loadout.LoadoutService
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.network.packets.SvoShopTransactionResultPacket
import ru.lavafrai.svogame.score.shop.SvoShopSessionService
import ru.lavafrai.svogame.score.shop.SvoShopEntrySnapshot
import ru.lavafrai.svogame.score.shop.SvoShopSnapshot
import ru.lavafrai.svogame.score.shop.SHOP_PAGE_SIZE

class SvoShopMenu(
    containerId: Int,
    inv: Inventory,
    blockPos: BlockPos,
    private val shopInventory: IItemHandler = ItemStackHandler(SHOP_PAGE_SIZE),
) : AbstractContainerMenu(Registration.SVO_SHOP_MENU, containerId) {
    val player: Player = inv.player
    // The open packet can reach the client before the block update. Only the server
    // checks the block and the interaction distance. The screen uses snapshots.
    private val levelAccess = if (player is ServerPlayer) {
        ContainerLevelAccess.create(player.serverLevel(), blockPos)
    } else ContainerLevelAccess.NULL
    private var transactionInProgress = false
    private var nextInventoryCheck = 0

    private var snapshot = SvoShopSnapshot(
        loading = true,
        version = 0,
        selectedTab = 0,
        selectedPage = 0,
        balance = 0,
        tabs = emptyList(),
        pageEntries = List(SHOP_PAGE_SIZE) { SvoShopEntrySnapshot(ItemStack.EMPTY) },
    )

    companion object {
        private val logger = LogUtils.getLogger()
        private const val SHOP_SLOT_COUNT = SHOP_PAGE_SIZE
        private const val HOTBAR_SLOT_COUNT = 9
        private const val PLAYER_INVENTORY_ROW_COUNT = 3
        private const val PLAYER_INVENTORY_COLUMN_COUNT = 9
        private const val PLAYER_INVENTORY_SLOT_COUNT = PLAYER_INVENTORY_ROW_COUNT * PLAYER_INVENTORY_COLUMN_COUNT
        private const val VANILLA_SLOT_COUNT = HOTBAR_SLOT_COUNT + PLAYER_INVENTORY_SLOT_COUNT
        private const val SHOP_FIRST_SLOT_INDEX = VANILLA_SLOT_COUNT
    }

    constructor(
        containerId: Int,
        inv: Inventory,
        extraData: FriendlyByteBuf,
    ) : this(
        containerId,
        inv,
        extraData.readBlockPos(),
    )

    init {
        addPlayerInventory(inv)
        addShopSlots()

        if (player is ServerPlayer) {
            val serverPlayer = player
            sendSnapshot(SvoShopSessionService.open(serverPlayer))
            refreshFromServer(serverPlayer)
        } else {
            SvoShopClientState.latestSnapshot?.let(::applySnapshot)
        }
    }

    fun currentSnapshot(): SvoShopSnapshot = snapshot

    override fun broadcastChanges() {
        super.broadcastChanges()
        val who = player as? ServerPlayer ?: return
        if (snapshot.loadouts == null || transactionInProgress || !carried.isEmpty ||
            who.containerMenu !== this || who.tickCount < nextInventoryCheck) return
        // Also catches pickups and changes to equipment not displayed as slots in the shop.
        nextInventoryCheck = who.tickCount + 4
        val updated = LoadoutService.inventoryUpdate(who, this) ?: return
        snapshot = snapshot.copy(loadouts = updated)
        SvoShopNetwork.sendToPlayer(who, SvoShopSnapshotPacket(snapshot))
    }

    internal fun isShopSlot(index: Int): Boolean =
        index in SHOP_FIRST_SLOT_INDEX until (SHOP_FIRST_SLOT_INDEX + SHOP_SLOT_COUNT)

    internal fun shopEntry(slot: Slot): SvoShopEntrySnapshot? =
        snapshot.pageEntries.getOrNull(slot.index - SHOP_FIRST_SLOT_INDEX)

    fun applySnapshot(snapshot: SvoShopSnapshot) {
        this.snapshot = snapshot
        if (shopInventory is ItemStackHandler) {
            repeat(SHOP_SLOT_COUNT) { index ->
                shopInventory.setStackInSlot(index, snapshot.pageEntries.getOrNull(index)?.icon?.copy() ?: ItemStack.EMPTY)
            }
        }
        broadcastChanges()
    }

    fun handleViewAction(tabIndex: Int, pageIndex: Int) {
        val serverPlayer = player as? ServerPlayer ?: return
        if (serverPlayer.containerMenu !== this || !stillValid(serverPlayer) || !carried.isEmpty) return
        sendSnapshot(SvoShopSessionService.updateView(serverPlayer, tabIndex, pageIndex))
        refreshFromServer(serverPlayer)
    }

    internal fun handleLoadout(action: () -> ShopTransactionResult) {
        val who = player as? ServerPlayer ?: return
        if (who.containerMenu !== this || !stillValid(who) || snapshot.loading ||
            snapshot.tabs.getOrNull(snapshot.selectedTab)?.id != LOADOUT_TAB) return
        if (transactionInProgress || !carried.isEmpty) {
            completeTransaction(who, ShopTransactionResult.PermissionDenied)
            return
        }
        transactionInProgress = true
        val result = try {
            action()
        } catch (error: Exception) {
            logger.error("Loadout action failed for {}", who.uuid, error)
            ShopTransactionResult.KitUnavailable
        }
        completeTransaction(who, result)
    }

    override fun clicked(slotId: Int, button: Int, clickType: ClickType, clickPlayer: Player) {
        if (isShopSlot(slotId)) {
            if (clickType != ClickType.PICKUP || button != 0 || !carried.isEmpty || transactionInProgress || snapshot.loading) {
                return
            }
            val serverPlayer = clickPlayer as? ServerPlayer ?: return
            if (serverPlayer !== player || serverPlayer.containerMenu !== this || !stillValid(serverPlayer)) return
            val slotIndex = slotId - SHOP_FIRST_SLOT_INDEX
            val product = SvoShopSessionService.getProductForSlot(serverPlayer, slotIndex) ?: return
            transactionInProgress = true
            try {
                ShopTransactionService.processTransactionAsync(serverPlayer, product, serverPlayer.serverLevel()) { result ->
                    completeTransaction(serverPlayer, result)
                }
            } catch (error: Exception) {
                logger.error(
                    "Failed to process SvoShop transaction for player '{}' ({})",
                    serverPlayer.scoreboardName,
                    serverPlayer.uuid,
                    error,
                )
                completeTransaction(
                    serverPlayer,
                    ShopTransactionResult.GenericFailure(
                        "gui.svoshop.shop.transaction.unknown",
                        listOf(error.message ?: error.javaClass.simpleName),
                    ),
                )
            }
            return
        }

        super.clicked(slotId, button, clickType, clickPlayer)
    }

    override fun quickMoveStack(playerIn: Player, index: Int): ItemStack = ItemStack.EMPTY

    override fun stillValid(player: Player): Boolean {
        return stillValid(levelAccess, player, Registration.SVO_SHOP_BLOCK)
    }

    override fun removed(player: Player) {
        super.removed(player)
        if (player.level().isClientSide) {
            SvoShopClientState.latestSnapshot = null
        }
        if (player is ServerPlayer) {
            SvoShopSessionService.close(player.uuid)
        }
    }

    private fun refreshFromServer(player: ServerPlayer, onRefreshed: () -> Unit = {}) {
        SvoShopSessionService.refreshAsync(player, onFinished = onRefreshed, onReady = ::sendSnapshot)
    }

    private fun completeTransaction(player: ServerPlayer, result: ShopTransactionResult) {
        SvoShopNetwork.sendToPlayer(player, SvoShopTransactionResultPacket(result))
        if (player.containerMenu !== this) return
        refreshFromServer(player) {
            transactionInProgress = false
        }
    }

    private fun sendSnapshot(snapshot: SvoShopSnapshot) {
        val serverPlayer = player as? ServerPlayer ?: return
        applySnapshot(snapshot)
        SvoShopNetwork.sendToPlayer(serverPlayer, SvoShopSnapshotPacket(snapshot))
    }

    private fun addPlayerInventory(playerInventory: Inventory) {
        for (row in 0 until PLAYER_INVENTORY_ROW_COUNT) {
            for (column in 0 until PLAYER_INVENTORY_COLUMN_COUNT) {
                addSlot(Slot(playerInventory, column + row * 9 + 9, 8 + column * 18, 84 + row * 18))
            }
        }
        for (column in 0 until HOTBAR_SLOT_COUNT) {
            addSlot(Slot(playerInventory, column, 8 + column * 18, 142))
        }
    }

    private fun addShopSlots() {
        repeat(SHOP_SLOT_COUNT) { index ->
            val x = 8 + (index % 9) * 18
            val y = 18 + (index / 9) * 18
            addSlot(object : SlotItemHandler(shopInventory, index, x, y) {
                override fun isActive(): Boolean = snapshot.loadouts == null

                override fun mayPickup(playerIn: Player): Boolean = false

                override fun mayPlace(stack: ItemStack): Boolean = false
            })
        }
    }
}
