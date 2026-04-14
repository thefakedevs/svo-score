package ru.lavafrai.svogame.score.gui

import com.mojang.logging.LogUtils
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ClickType
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.items.SlotItemHandler
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.blocks.SvoShopBlockEntity
import ru.lavafrai.svogame.score.economy.ShopTransactionService
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.network.packets.SvoShopTransactionResultPacket
import ru.lavafrai.svogame.score.shop.SvoShopSessionService
import ru.lavafrai.svogame.score.shop.SvoShopEntrySnapshot
import ru.lavafrai.svogame.score.shop.SvoShopSnapshot

class SvoShopMenu(
    containerId: Int,
    inv: Inventory,
    val blockEntity: SvoShopBlockEntity,
    private val shopInventory: IItemHandler = ItemStackHandler(27),
) : AbstractContainerMenu(Registration.SVO_SHOP_MENU, containerId) {
    private val logger = LogUtils.getLogger()
    private val levelAccess = ContainerLevelAccess.create(blockEntity.level!!, blockEntity.blockPos)
    val player: Player = inv.player

    private var snapshot = SvoShopSnapshot(
        loading = true,
        version = 0,
        selectedTab = 0,
        selectedPage = 0,
        balance = 0,
        tabs = emptyList(),
        pageEntries = List(27) { SvoShopEntrySnapshot(ItemStack.EMPTY) },
    )

    companion object {
        private const val SHOP_SLOT_COUNT = 27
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
        inv.player.level().getBlockEntity(extraData.readBlockPos()) as SvoShopBlockEntity,
        ItemStackHandler(SHOP_SLOT_COUNT),
    )

    init {
        addPlayerInventory(inv)
        addShopSlots()

        SvoShopClientState.latestSnapshot?.let(::applySnapshot)

        if (player is ServerPlayer) {
            val serverPlayer = player as ServerPlayer
            sendSnapshot(SvoShopSessionService.open(serverPlayer))
            refreshFromServer(serverPlayer)
        }
    }

    fun currentSnapshot(): SvoShopSnapshot = snapshot

    fun applySnapshot(snapshot: SvoShopSnapshot) {
        logger.info(
            "Applying SvoShop snapshot in menu: version={}, loading={}, entries={}",
            snapshot.version,
            snapshot.loading,
            snapshot.pageEntries.take(6).joinToString(prefix = "[", postfix = if (snapshot.pageEntries.size > 6) ", ...]" else "]") { entry ->
                "${entry.icon.item} x${entry.icon.count} badge=${entry.countText ?: "-"} empty=${entry.icon.isEmpty}"
            }
        )
        this.snapshot = snapshot
        if (shopInventory is ItemStackHandler) {
            repeat(SHOP_SLOT_COUNT) { index ->
                shopInventory.setStackInSlot(index, snapshot.pageEntries.getOrNull(index)?.icon?.copy() ?: ItemStack.EMPTY)
            }
        }
        logger.info(
            "Menu slot state after apply: {}",
            (0 until SHOP_SLOT_COUNT).take(6).joinToString(prefix = "[", postfix = if (SHOP_SLOT_COUNT > 6) ", ...]" else "]") { index ->
                val stack = if (shopInventory is ItemStackHandler) shopInventory.getStackInSlot(index) else ItemStack.EMPTY
                "${stack.item} x${stack.count} empty=${stack.isEmpty}"
            }
        )
        broadcastChanges()
    }

    fun handleViewAction(tabIndex: Int, pageIndex: Int) {
        val serverPlayer = player as? ServerPlayer ?: return
        sendSnapshot(SvoShopSessionService.updateView(serverPlayer, tabIndex, pageIndex))
    }

    override fun clicked(slotId: Int, button: Int, clickType: ClickType, clickPlayer: Player) {
        if (slotId in SHOP_FIRST_SLOT_INDEX until (SHOP_FIRST_SLOT_INDEX + SHOP_SLOT_COUNT)) {
            val serverPlayer = clickPlayer as? ServerPlayer ?: return
            val slotIndex = slotId - SHOP_FIRST_SLOT_INDEX
            val product = SvoShopSessionService.getProductForSlot(serverPlayer, slotIndex) ?: return
            val result = ShopTransactionService.processTransaction(serverPlayer, product, serverPlayer.serverLevel())
            SvoShopNetwork.sendToPlayer(serverPlayer, SvoShopTransactionResultPacket(result))
            refreshFromServer(serverPlayer)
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

    private fun refreshFromServer(player: ServerPlayer) {
        sendSnapshot(SvoShopSessionService.refresh(player))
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
                override fun mayPickup(playerIn: Player): Boolean = false

                override fun mayPlace(stack: ItemStack): Boolean = false
            })
        }
    }
}
