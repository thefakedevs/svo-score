package ru.lavafrai.svogame.score.economy

import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

data class ShopTab(
    val id: String,
    val icon: ItemStack,
    val name: Component,
    val filters: List<String>,
    val products: List<ShopProduct>,
    val placement: ShopTabPlacement = ShopTabPlacement.TOP,
)

enum class ShopTabPlacement {
    TOP,
    RIGHT,
}
