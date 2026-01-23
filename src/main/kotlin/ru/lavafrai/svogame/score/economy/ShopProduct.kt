package ru.lavafrai.svogame.score.economy

import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack

sealed class ShopProduct {
    abstract val price: Int
    abstract val filters: List<String>
    abstract val lore: List<String>
    
    data class ItemProduct(
        val itemStack: ItemStack,
        override val price: Int,
        override val filters: List<String>,
        override val lore: List<String>
    ) : ShopProduct()
    
    data class EntityProduct(
        val entityType: ResourceLocation,
        val displayItem: ItemStack,
        val spawnCategories: List<String>,
        val nbt: CompoundTag?,
        override val price: Int,
        override val filters: List<String>,
        override val lore: List<String>
    ) : ShopProduct()
}
