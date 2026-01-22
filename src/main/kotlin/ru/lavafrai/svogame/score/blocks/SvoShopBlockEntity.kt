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
import ru.lavafrai.svogame.score.economy.ShopTab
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

    private fun createTradeItem(item: Item, count: Int, price: Int): ItemStack {
        val stack = ItemStack(item, count)
        val tag = stack.orCreateTag
        tag.putInt("price", price)

        val display = if (tag.contains("display", 10)) tag.getCompound("display") else {
            val d = CompoundTag()
            tag.put("display", d)
            d
        }

        val loreList = ListTag()
        loreList.add(StringTag.valueOf(Component.Serializer.toJson(Component.translatable("gui.score.shop.price", price).withStyle(ChatFormatting.GOLD))))
        display.put("Lore", loreList)

        return stack
    }

    fun canBuy(player: Player, item: ItemStack): Boolean {
        val tag = item.tag
        if (tag != null && tag.contains("svo_shop_filters", 9)) {
            val filtersList = tag.getList("svo_shop_filters", 8)
            if (filtersList.isNotEmpty()) {
                val filters = filtersList.map { it.asString }
                if (!ShopConfigManager.checkFilters(player, filters)) return false
            }
        }
        return true
    }


    fun canBuy(player: Player): Boolean {
        // Deprecated, use with Item
        return true
    }

    fun processTransaction(player: Player, item: ItemStack): ShopTransactionResult {
        if (!canBuy(player, item)) return ShopTransactionResult.PERMISSION_DENIED

        val price = item.tag?.getInt("price") ?: 0

        if (player is ServerPlayer) {
            val moneyManager = PlayerBalanceManager.get(player.level() as ServerLevel)

            if (moneyManager.getBalance(player.uuid) < price) {
                return ShopTransactionResult.NOT_ENOUGH_MONEY
            }

            val boughtItem = item.copy()
            val tag = boughtItem.tag
            if (tag != null) {
                tag.remove("price")
                tag.remove("svo_shop_filters")

                if (tag.contains("display", 10)) {
                    val display = tag.getCompound("display")
                    if (display.contains("Lore", 9)) {
                        val lore = display.getList("Lore", 8)
                        if (lore.isNotEmpty()) {
                            lore.removeAt(lore.size - 1)
                        }
                    }
                }
            }

            if (!player.inventory.add(boughtItem)) {
                return ShopTransactionResult.NO_SPACE
            }

            moneyManager.removeBalance(player.uuid, price)
            return ShopTransactionResult.SUCCESS
        }

        return ShopTransactionResult.PERMISSION_DENIED
    }
}
