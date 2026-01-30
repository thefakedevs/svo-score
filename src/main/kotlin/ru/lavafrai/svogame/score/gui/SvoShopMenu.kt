package ru.lavafrai.svogame.score.gui

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ClickType
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.DataSlot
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

class SvoShopMenu(
    pContainerId: Int,
    inv: Inventory,
    val blockEntity: SvoShopBlockEntity,
    private val shopInventory: IItemHandler = ItemStackHandler(27)
): AbstractContainerMenu(Registration.SVO_SHOP_MENU, pContainerId) {
    private val levelAccess = ContainerLevelAccess.create(blockEntity.level!!, blockEntity.blockPos)
    val player = inv.player
    private val balanceData = DataSlot.standalone()
    private val statusData = DataSlot.standalone()
    private val tabData = DataSlot.standalone()
    private val pageData = DataSlot.standalone()

    // Client-side constructor
    constructor(pContainerId: Int, inv: Inventory, extraData: FriendlyByteBuf) : this(
        pContainerId,
        inv,
        inv.player.level().getBlockEntity(extraData.readBlockPos()) as SvoShopBlockEntity,
        ItemStackHandler(27)
    )

    init {
        // checkContainerSize(inv, 27) // removed as strict check not applicable
        addPlayerInventory(inv)
        addBlockEntitySlots()
        addDataSlot(balanceData)
        addDataSlot(statusData)
        addDataSlot(tabData)
        addDataSlot(pageData)

        // Initial load
        if (!inv.player.level().isClientSide) {
            loadPage()
        }
    }

    private val HOTBAR_SLOT_COUNT = 9
    private val PLAYER_INVENTORY_ROW_COUNT = 3
    private val PLAYER_INVENTORY_COLUMN_COUNT = 9
    private val PLAYER_INVENTORY_SLOT_COUNT = PLAYER_INVENTORY_COLUMN_COUNT * PLAYER_INVENTORY_ROW_COUNT
    private val VANILLA_SLOT_COUNT = HOTBAR_SLOT_COUNT + PLAYER_INVENTORY_SLOT_COUNT
    private val VANILLA_FIRST_SLOT_INDEX = 0
    private val TE_INVENTORY_FIRST_SLOT_INDEX = VANILLA_FIRST_SLOT_INDEX + VANILLA_SLOT_COUNT
    private val TE_INVENTORY_SLOT_COUNT = 27

    override fun clicked(pSlotId: Int, pButton: Int, pClickType: ClickType, pPlayer: Player) {
        if (pSlotId in TE_INVENTORY_FIRST_SLOT_INDEX until TE_INVENTORY_FIRST_SLOT_INDEX + TE_INVENTORY_SLOT_COUNT) {
            if (!pPlayer.level().isClientSide) {
                if (getSlot(pSlotId).hasItem()) {
                    // Найти соответствующий ShopProduct по индексу слота
                    val slotIndex = pSlotId - TE_INVENTORY_FIRST_SLOT_INDEX
                    val tabs = blockEntity.getVisibleTabs(pPlayer)
                    val tabIndex = tabData.get()
                    val pageIndex = pageData.get()
                    
                    if (tabIndex in tabs.indices) {
                        val allItems = tabs[tabIndex].products
                        val allowedItems = allItems.filter { blockEntity.canBuy(pPlayer, it) }
                        val productIndex = pageIndex * 27 + slotIndex
                        
                        if (productIndex in allowedItems.indices) {
                            val product = allowedItems[productIndex]
                            val result = blockEntity.processTransaction(pPlayer, product)
                            setStatus(result)
                        }
                    }
                }
            }
            return
        }
        super.clicked(pSlotId, pButton, pClickType, pPlayer)
    }

    private fun setStatus(code: ShopTransactionResult) {
        // Старый механизм через DataSlot (оставляем для fallback)
        val current = statusData.get()
        val counter = (current shr 8) + 1
        statusData.set((counter shl 8) or (code.id and 0xFF))
        
        // Новый механизм через Custom Packet
        if (player is ServerPlayer) {
            val serialized = ShopTransactionResultSerializer.serialize(code)
            val packet = ShopTransactionResultPacket(serialized)
            ScoreNetwork.CHANNEL.send(
                PacketDistributor.PLAYER.with { player },
                packet
            )
        }
        
        broadcastChanges()
    }

    fun getStatus(): Int {
        return statusData.get()
    }

    fun getTab(): Int {
        return tabData.get()
    }

    fun getPage(): Int {
        return pageData.get()
    }

    fun handleClientAction(tabIndex: Int, pageIndex: Int) {
        tabData.set(tabIndex)
        pageData.set(pageIndex)
        loadPage()
        broadcastChanges()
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
            val tabIndex = tabData.get()
            val pageIndex = pageData.get()

            if (tabIndex in tabs.indices) {
                val allItems = tabs[tabIndex].products
                // Only show allowed items
                val allowedItems = allItems.filter { blockEntity.canBuy(player, it) }
                
                val start = pageIndex * 27
                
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
            val fullBalance = moneyManager.getBalance(player.uuid)

            // DataSlot для обратной совместимости (ограничен 16 битами)
            balanceData.set(fullBalance.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()))

            // Отправка полного баланса через пакет
            val packet = PlayerBalancePacket(fullBalance)
            ScoreNetwork.CHANNEL.send(
                PacketDistributor.PLAYER.with { player },
                packet
            )
        }
        super.broadcastChanges()
    }

    fun getBalance(): Int {
        return balanceData.get()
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