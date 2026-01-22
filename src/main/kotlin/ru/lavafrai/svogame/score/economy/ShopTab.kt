package ru.lavafrai.svogame.score.economy

import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

data class ShopTab(
    val icon: ItemStack,
    val name: Component,
    val items: List<ItemStack>
)

