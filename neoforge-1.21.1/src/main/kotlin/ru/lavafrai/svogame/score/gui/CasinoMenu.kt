package ru.lavafrai.svogame.score.gui

import net.minecraft.core.BlockPos
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ClickType
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.items.IItemHandler
import net.neoforged.neoforge.items.ItemStackHandler
import net.neoforged.neoforge.items.SlotItemHandler
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.CasinoSnapshotPacket
import ru.lavafrai.svogame.score.shop.CasinoLootboxEntrySnapshot
import ru.lavafrai.svogame.score.shop.CasinoOpeningService
import ru.lavafrai.svogame.score.shop.CasinoSessionService
import ru.lavafrai.svogame.score.shop.CasinoSnapshot
import ru.lavafrai.svogame.score.shop.CasinoView

class CasinoMenu(
    containerId: Int,
    inv: Inventory,
    private val blockPos: BlockPos,
    private val lootboxInventory: IItemHandler = ItemStackHandler(27),
) : AbstractContainerMenu(Registration.CASINO_MENU, containerId) {
    val player: Player = inv.player
    // A snapshot can arrive before the client knows about this block.
    private val levelAccess = if (player is ServerPlayer) {
        ContainerLevelAccess.create(player.serverLevel(), blockPos)
    } else ContainerLevelAccess.NULL

    private var snapshot = CasinoSnapshot(
        loading = true,
        version = 0,
        view = CasinoView.LIST,
        selectedPage = 0,
        totalEntries = 0,
        pageEntries = List(LOOTBOX_SLOT_COUNT) { CasinoLootboxEntrySnapshot(ItemStack.EMPTY, "", "", net.minecraft.network.chat.Component.empty(), 0, false) },
        detail = null,
    )

    companion object {
        private const val LOOTBOX_SLOT_COUNT = 27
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
        addLootboxSlots()

        if (player is ServerPlayer) {
            val serverPlayer = player
            sendSnapshot(CasinoSessionService.open(serverPlayer))
            refreshFromServer(serverPlayer)
        } else {
            SvoShopClientState.latestCasinoSnapshot?.let(::applySnapshot)
        }
    }

    fun currentSnapshot(): CasinoSnapshot = snapshot

    fun applySnapshot(snapshot: CasinoSnapshot) {
        this.snapshot = snapshot
        if (lootboxInventory is ItemStackHandler) {
            repeat(LOOTBOX_SLOT_COUNT) { index ->
                lootboxInventory.setStackInSlot(index, snapshot.pageEntries.getOrNull(index)?.icon?.copy() ?: ItemStack.EMPTY)
            }
        }
        broadcastChanges()
    }

    fun handlePageAction(pageIndex: Int) {
        val serverPlayer = player as? ServerPlayer ?: return
        sendSnapshot(CasinoSessionService.updatePage(serverPlayer, pageIndex))
    }

    fun handleBackAction() {
        val serverPlayer = player as? ServerPlayer ?: return
        sendSnapshot(CasinoSessionService.backToList(serverPlayer))
    }

    fun handleOpenAction() {
        val serverPlayer = player as? ServerPlayer ?: return
        val context = CasinoSessionService.getOpeningContext(serverPlayer) ?: return
        CasinoOpeningService.startOpening(
            player = serverPlayer,
            level = serverPlayer.serverLevel(),
            pos = blockPos,
            lootbox = context.lootbox,
            knownDrops = context.drops,
        )
    }

    override fun clicked(slotId: Int, button: Int, clickType: ClickType, clickPlayer: Player) {
        if (slotId in 0 until LOOTBOX_SLOT_COUNT && snapshot.view == CasinoView.LIST) {
            val serverPlayer = clickPlayer as? ServerPlayer ?: return
            val loadingSnapshot = CasinoSessionService.selectSlotAsync(serverPlayer, slotId, ::sendSnapshot)
            sendSnapshot(loadingSnapshot)
            return
        }

        super.clicked(slotId, button, clickType, clickPlayer)
    }

    override fun quickMoveStack(playerIn: Player, index: Int): ItemStack = ItemStack.EMPTY

    override fun stillValid(player: Player): Boolean {
        return stillValid(levelAccess, player, Registration.CASINO_BLOCK)
    }

    override fun removed(player: Player) {
        super.removed(player)
        if (player.level().isClientSide) {
            SvoShopClientState.latestCasinoSnapshot = null
        }
        if (player is ServerPlayer) {
            CasinoSessionService.close(player.uuid)
        }
    }

    private fun refreshFromServer(player: ServerPlayer) {
        CasinoSessionService.refreshAsync(player, ::sendSnapshot)
    }

    private fun sendSnapshot(snapshot: CasinoSnapshot) {
        val serverPlayer = player as? ServerPlayer ?: return
        applySnapshot(snapshot)
        SvoShopNetwork.sendToPlayer(serverPlayer, CasinoSnapshotPacket(snapshot))
    }

    private fun addLootboxSlots() {
        repeat(LOOTBOX_SLOT_COUNT) { index ->
            val x = 8 + (index % 9) * 18
            val y = 18 + (index / 9) * 18
            addSlot(object : SlotItemHandler(lootboxInventory, index, x, y) {
                override fun mayPickup(playerIn: Player): Boolean = false

                override fun mayPlace(stack: ItemStack): Boolean = false

                override fun isActive(): Boolean = snapshot.view == CasinoView.LIST
            })
        }
    }
}
