package ru.lavafrai.svogame.score.blocks

import net.minecraft.world.MenuProvider
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.gui.SvoShopMenu

class SvoShopBlockEntity(
    pos: BlockPos,
    blockState: BlockState,
) : BlockEntity(Registration.SVO_SHOP_BE, pos, blockState), MenuProvider {
    override fun getDisplayName(): Component = Component.translatable("block.svoshop.svo_shop")

    override fun createMenu(containerId: Int, playerInventory: Inventory, player: Player): AbstractContainerMenu {
        return SvoShopMenu(containerId, playerInventory, blockPos)
    }
}
