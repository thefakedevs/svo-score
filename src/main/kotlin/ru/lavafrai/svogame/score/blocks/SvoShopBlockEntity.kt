package ru.lavafrai.svogame.score.blocks

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.MenuProvider
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemStackHandler
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopProduct
import ru.lavafrai.svogame.score.economy.ShopTab
import ru.lavafrai.svogame.score.economy.ShopTransactionService
import ru.lavafrai.svogame.score.gui.ShopTransactionResult
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import net.minecraft.world.item.Items
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.nbt.CompoundTag

class SvoShopBlockEntity(
    pPos: BlockPos,
    pBlockState: BlockState
): BlockEntity(
    Registration.SVO_SHOP_BE,
    pPos,
    pBlockState,
), MenuProvider {

    override fun getDisplayName(): Component {
        return Component.literal("SVO Shop")
    }

    override fun createMenu(pContainerId: Int, pPlayerInventory: Inventory, pPlayer: Player): AbstractContainerMenu {
        return SvoShopMenu(pContainerId, pPlayerInventory, this)
    }

    fun getShopTabs(): List<ShopTab> {
        return ShopConfigManager.getTabs()
    }

    fun getVisibleTabs(player: Player): List<ShopTab> {
        return ShopConfigManager.getFilteredTabs(player)
    }

    fun canBuy(player: Player, item: ItemStack): Boolean {
        return ShopTransactionService.canPurchase(player, item)
    }

    fun canBuy(player: Player, product: ShopProduct): Boolean {
        return ShopTransactionService.canPurchase(player, product)
    }

    fun processTransaction(player: Player, product: ShopProduct): ShopTransactionResult {
        if (player is ServerPlayer) {
            return ShopTransactionService.processTransaction(player, product, player.level() as ServerLevel)
        }
        return ShopTransactionResult.PERMISSION_DENIED
    }
    
    // Legacy method for backward compatibility
    fun processTransaction(player: Player, item: ItemStack): ShopTransactionResult {
        if (player is ServerPlayer) {
            return ShopTransactionService.processTransaction(player, item, player.level() as ServerLevel)
        }
        return ShopTransactionResult.PERMISSION_DENIED
    }
}
