package ru.lavafrai.svogame.score.shop

import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

data class CasinoSnapshot(
    val loading: Boolean,
    val version: Long,
    val view: CasinoView,
    val selectedPage: Int,
    val totalEntries: Int,
    val pageEntries: List<CasinoLootboxEntrySnapshot>,
    val detail: CasinoLootboxDetailSnapshot?,
)

enum class CasinoView {
    LIST,
    DETAIL,
}

data class CasinoLootboxEntrySnapshot(
    val icon: ItemStack,
    val lootboxId: String,
    val assetKey: String,
    val name: Component,
    val amount: Int,
    val isOpenable: Boolean,
    val countText: String? = null,
)

data class CasinoLootboxDetailSnapshot(
    val icon: ItemStack,
    val lootboxId: String,
    val assetKey: String,
    val name: Component,
    val description: Component,
    val amount: Int,
    val drops: List<CasinoLootboxDropSnapshot>,
)

data class CasinoLootboxDropSnapshot(
    val icon: ItemStack,
    val name: Component,
    val amountText: Component,
    val chanceText: Component,
)
