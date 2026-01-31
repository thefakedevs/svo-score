package ru.lavafrai.svogame.score.gui

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerLevel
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
import net.minecraftforge.network.PacketDistributor
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.blocks.SvoShopBlockEntity
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.economy.ShopTransactionService
import ru.lavafrai.svogame.score.network.ScoreNetwork
import ru.lavafrai.svogame.score.network.packets.ShopTransactionResultPacket
import ru.lavafrai.svogame.score.network.packets.PlayerBalancePacket
import ru.lavafrai.svogame.score.network.packets.ShopStatePacket

class SvoShopMenu(
    pContainerId: Int,
    inv: Inventory,
    val blockEntity: SvoShopBlockEntity,
    private val shopInventory: IItemHandler = ItemStackHandler(27)
): AbstractContainerMenu(Registration.SVO_SHOP_MENU, pContainerId) {
    private val levelAccess = ContainerLevelAccess.create(blockEntity.level!!, blockEntity.blockPos)
    val player: Player = inv.player
    
    // Состояние магазина (синхронизируется через каналы)
    private var currentTab: Int = 0
    private var currentPage: Int = 0

    companion object {
        private const val HOTBAR_SLOT_COUNT = 9
        private const val PLAYER_INVENTORY_ROW_COUNT = 3
        private const val PLAYER_INVENTORY_COLUMN_COUNT = 9
        private const val PLAYER_INVENTORY_SLOT_COUNT = PLAYER_INVENTORY_COLUMN_COUNT * PLAYER_INVENTORY_ROW_COUNT
        private const val VANILLA_SLOT_COUNT = HOTBAR_SLOT_COUNT + PLAYER_INVENTORY_SLOT_COUNT
        private const val VANILLA_FIRST_SLOT_INDEX = 0
        private const val TE_INVENTORY_FIRST_SLOT_INDEX = VANILLA_FIRST_SLOT_INDEX + VANILLA_SLOT_COUNT
        private const val TE_INVENTORY_SLOT_COUNT = 27
    }

    // Client-side constructor
    constructor(
        pContainerId: Int,
        inv: Inventory,
        extraData: FriendlyByteBuf
    ) : this(
        pContainerId,
        inv,
        inv.player.level().getBlockEntity(extraData.readBlockPos()) as SvoShopBlockEntity,
        ItemStackHandler(27)
    )

    init {
        addPlayerInventory(inv)
        addBlockEntitySlots()

        // Начальная загрузка и синхронизация
        if (!inv.player.level().isClientSide) {
            loadPage()
            syncState()
        }
    }

    override fun clicked(
        pSlotId: Int,
        pButton: Int,
        pClickType: ClickType,
        pPlayer: Player
    ) {
        if (pSlotId in TE_INVENTORY_FIRST_SLOT_INDEX until (TE_INVENTORY_FIRST_SLOT_INDEX + TE_INVENTORY_SLOT_COUNT)) {
            if (!pPlayer.level().isClientSide) {
                if (getSlot(pSlotId).hasItem()) {
                    // Найти соответствующий ShopProduct по индексу слота
                    val slotIndex = pSlotId - TE_INVENTORY_FIRST_SLOT_INDEX
                    val tabs = blockEntity.getVisibleTabs(pPlayer)
                    
                    if (currentTab in tabs.indices) {
                        val allItems = tabs[currentTab].products
                        val allowedItems = allItems.filter { blockEntity.canBuy(pPlayer, it) }
                        val productIndex = currentPage * 27 + slotIndex
                        
                        if (productIndex in allowedItems.indices) {
                            val product = allowedItems[productIndex]
                            val result = blockEntity.processTransaction(pPlayer, product)
                            sendTransactionResult(result)
                        }
                    }
                }
            }
            return
        }
        super.clicked(pSlotId, pButton, pClickType, pPlayer)
    }

    private fun sendTransactionResult(result: ShopTransactionResult) {
        if (player is ServerPlayer) {
            val serialized = ShopTransactionResultSerializer.serialize(result)
            val packet = ShopTransactionResultPacket(serialized)
            ScoreNetwork.CHANNEL.send(
                PacketDistributor.PLAYER.with { player },
                packet
            )
        }
        broadcastChanges()
    }

    fun getTab(): Int = currentTab

    fun getPage(): Int = currentPage

    fun handleClientAction(tabIndex: Int, pageIndex: Int) {
        currentTab = tabIndex
        currentPage = pageIndex
        loadPage()
        syncState()
        broadcastChanges()
    }
    
    /**
     * Синхронизирует состояние магазина с клиентом через каналы
     */
    private fun syncState() {
        if (player is ServerPlayer) {
            val packet = ShopStatePacket(currentTab, currentPage)
            ScoreNetwork.CHANNEL.send(
                PacketDistributor.PLAYER.with { player },
                packet
            )
        }
    }

    /**
     * Обновляет содержимое магазина.
     * Должно вызываться при изменении данных (например, после получения пакета с обновленными вкладками).
     */
    fun refreshShopContent() {
        loadPage()
    }

    private fun loadPage() {
        if (shopInventory is ItemStackHandler) {
            val tabs = blockEntity.getVisibleTabs(player)

            if (currentTab in tabs.indices) {
                val allItems = tabs[currentTab].products
                val allowedItems = allItems.filter { blockEntity.canBuy(player, it) }
                
                val start = currentPage * 27
                
                for (i in 0 until 27) {
                    if (start + i < allowedItems.size) {
                        shopInventory.setStackInSlot(i, ShopTransactionService.formatTradeProduct(allowedItems[start + i]))
                    } else {
                        shopInventory.setStackInSlot(i, ItemStack.EMPTY)
                    }
                }
            } else {
                for (i in 0 until 27) shopInventory.setStackInSlot(i, ItemStack.EMPTY)
            }
        }
    }

    override fun broadcastChanges() {
        if (!player.level().isClientSide && player is ServerPlayer) {
            val moneyManager = PlayerBalanceManager.get(player.level() as ServerLevel)
            val balance = moneyManager.getBalance(player.uuid)

            // Отправка баланса через канал
            val packet = PlayerBalancePacket(balance)
            ScoreNetwork.CHANNEL.send(
                PacketDistributor.PLAYER.with { player },
                packet
            )
        }
        super.broadcastChanges()
    }

    override fun quickMoveStack(playerIn: Player, index: Int): ItemStack {
        var itemstack = ItemStack.EMPTY
        val slot = slots[index]
        if (slot.hasItem()) {
            val itemstack1 = slot.item
            itemstack = itemstack1.copy()
            if (index < VANILLA_SLOT_COUNT) {
                if (!moveItemStackTo(itemstack1, TE_INVENTORY_FIRST_SLOT_INDEX, TE_INVENTORY_FIRST_SLOT_INDEX + TE_INVENTORY_SLOT_COUNT, false)) {
                    return ItemStack.EMPTY
                }
            } else if (index < TE_INVENTORY_FIRST_SLOT_INDEX + TE_INVENTORY_SLOT_COUNT) {
                // Prevent move from shop
                return ItemStack.EMPTY
            } else {
                return ItemStack.EMPTY
            }
            if (itemstack1.isEmpty) {
                slot.set(ItemStack.EMPTY)
            } else {
                slot.setChanged()
            }
        }
        return itemstack
    }

    override fun stillValid(pPlayer: Player): Boolean {
        return stillValid(levelAccess, pPlayer, Registration.SVO_SHOP_BLOCK)
    }

    private fun addPlayerInventory(playerInventory: Inventory) {
        for (i in 0..2) {
            for (l in 0..8) {
                addSlot(Slot(playerInventory, l + i * 9 + 9, 8 + l * 18, 84 + i * 18))
            }
        }
        for (i in 0..8) {
            addSlot(Slot(playerInventory, i, 8 + i * 18, 142))
        }
    }

    private fun addBlockEntitySlots() {
        val handler = shopInventory
        for (i in 0..2) {
            for (l in 0..8) {
                addSlot(object : SlotItemHandler(handler, l + i * 9, 8 + l * 18, 18 + i * 18) {
                    override fun mayPickup(playerIn: Player): Boolean {
                        return false
                    }

                    override fun mayPlace(stack: ItemStack): Boolean {
                        return false
                    }
                })
            }
        }
    }
}