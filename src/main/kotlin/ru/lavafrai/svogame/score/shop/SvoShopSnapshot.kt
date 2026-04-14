package ru.lavafrai.svogame.score.shop

import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

data class SvoShopSnapshot(
    val loading: Boolean,
    val version: Long,
    val selectedTab: Int,
    val selectedPage: Int,
    val balance: Int,
    val tabs: List<SvoShopTabSnapshot>,
    val pageEntries: List<SvoShopEntrySnapshot>,
)

data class SvoShopTabSnapshot(
    val id: String,
    val name: Component,
    val icon: ItemStack,
    val totalEntries: Int,
)

data class SvoShopEntrySnapshot(
    val icon: ItemStack,
    val countText: String? = null,
)
