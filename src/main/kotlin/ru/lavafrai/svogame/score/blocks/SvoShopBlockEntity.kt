package ru.lavafrai.svogame.score.blocks

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.MenuProvider
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.ItemStackHandler
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import net.minecraft.world.item.Items
import net.minecraft.world.item.ItemStack

class SvoShopBlockEntity(
    pPos: BlockPos,
    pBlockState: BlockState
): BlockEntity(
    Registration.SVO_SHOP_BE,
    pPos,
    pBlockState,
), MenuProvider {
    private val itemHandler = object: ItemStackHandler(27) {
        override fun onContentsChanged(slot: Int) {
            setChanged()
        }
    }
    private val lazyItemHandler = LazyOptional.of { itemHandler }

    private fun refreshShop() {
        // Mock items calculation - strictly server side
        itemHandler.setStackInSlot(0, ItemStack(Items.DIAMOND, 1))
        itemHandler.setStackInSlot(1, ItemStack(Items.GOLD_INGOT, 5))
        itemHandler.setStackInSlot(2, ItemStack(Items.APPLE, 10))
    }

    override fun getDisplayName(): Component {
        return Component.literal("SVO Shop")
    }

    override fun createMenu(pContainerId: Int, pPlayerInventory: Inventory, pPlayer: Player): AbstractContainerMenu {
        return SvoShopMenu(pContainerId, pPlayerInventory, this)
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return lazyItemHandler.cast()
        }
        return super.getCapability(cap, side)
    }

    override fun onLoad() {
        super.onLoad()
        if (level != null && !level!!.isClientSide) {
            refreshShop()
        }
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        lazyItemHandler.invalidate()
    }

    override fun saveAdditional(pTag: CompoundTag) {
        pTag.put("inventory", itemHandler.serializeNBT())
        super.saveAdditional(pTag)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        itemHandler.deserializeNBT(pTag.getCompound("inventory"))
    }
}
