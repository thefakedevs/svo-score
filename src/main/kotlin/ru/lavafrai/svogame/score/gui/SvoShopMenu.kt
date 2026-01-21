package ru.lavafrai.svogame.score.gui

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.items.SlotItemHandler
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.blocks.SvoShopBlockEntity

class SvoShopMenu(
    pContainerId: Int,
    inv: Inventory,
    blockEntity: BlockEntity
): AbstractContainerMenu(Registration.SVO_SHOP_MENU, pContainerId) {
    private val blockEntity: SvoShopBlockEntity = blockEntity as SvoShopBlockEntity
    private val levelAccess = ContainerLevelAccess.create(blockEntity.level!!, blockEntity.blockPos)

    // Client-side constructor
    constructor(pContainerId: Int, inv: Inventory, extraData: FriendlyByteBuf) : this(
        pContainerId,
        inv,
        inv.player.level().getBlockEntity(extraData.readBlockPos())!!
    )

    init {
        // checkContainerSize(inv, 27) // removed as strict check not applicable
        addPlayerInventory(inv)
        addBlockEntitySlots()
    }

    private val HOTBAR_SLOT_COUNT = 9
    private val PLAYER_INVENTORY_ROW_COUNT = 3
    private val PLAYER_INVENTORY_COLUMN_COUNT = 9
    private val PLAYER_INVENTORY_SLOT_COUNT = PLAYER_INVENTORY_COLUMN_COUNT * PLAYER_INVENTORY_ROW_COUNT
    private val VANILLA_SLOT_COUNT = HOTBAR_SLOT_COUNT + PLAYER_INVENTORY_SLOT_COUNT
    private val VANILLA_FIRST_SLOT_INDEX = 0
    private val TE_INVENTORY_FIRST_SLOT_INDEX = VANILLA_FIRST_SLOT_INDEX + VANILLA_SLOT_COUNT
    private val TE_INVENTORY_SLOT_COUNT = 27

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
                return ItemStack.EMPTY;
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
        this.blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent { handler ->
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
}
