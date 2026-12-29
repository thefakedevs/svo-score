package ru.lavafrai.svogame.score.shop

import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import ru.lavafrai.svogame.score.economy.ShopTabPlacement
import ru.lavafrai.svogame.score.loadout.LoadoutView

internal const val SHOP_PAGE_SIZE = 27
internal fun shopPageCount(entries: Int) = 1 + (entries.coerceAtLeast(1) - 1) / SHOP_PAGE_SIZE

data class SvoShopSnapshot(
    val loading: Boolean,
    val version: Long,
    val selectedTab: Int,
    val selectedPage: Int,
    val balance: Int,
    val tabs: List<SvoShopTabSnapshot>,
    val pageEntries: List<SvoShopEntrySnapshot>,
    val loadouts: LoadoutView? = null,
)

data class SvoShopTabSnapshot(
    val id: String,
    val name: Component,
    val icon: ItemStack,
    val totalEntries: Int,
    val placement: ShopTabPlacement = ShopTabPlacement.TOP,
) {
    val pageCount: Int get() = shopPageCount(totalEntries)
}

data class SvoShopEntrySnapshot(
    val icon: ItemStack,
    val countText: String? = null,
)
