package ru.lavafrai.svogame.score.economy

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack

sealed class ShopProduct {
    abstract val id: String
    abstract val filters: List<String>
    abstract val display: ShopProductDisplay

    abstract fun action(): ShopProductAction

    data class ItemProduct(
        override val id: String,
        override val display: ShopProductDisplay,
        val grantItemStack: ItemStack,
        val price: Int,
        override val filters: List<String>,
    ) : ShopProduct() {
        override fun action(): ShopProductAction = ShopProductAction.Purchase(price)
    }

    data class EntityProduct(
        override val id: String,
        override val display: ShopProductDisplay,
        val entityType: ResourceLocation,
        val spawnCategories: List<String>,
        val nbt: CompoundTag?,
        val price: Int,
        override val filters: List<String>,
    ) : ShopProduct() {
        override fun action(): ShopProductAction = ShopProductAction.Purchase(price)
    }

    data class KitProduct(
        override val id: String,
        override val display: ShopProductDisplay,
        val kitId: String,
        override val filters: List<String>,
    ) : ShopProduct() {
        override fun action(): ShopProductAction = ShopProductAction.ClaimKit(kitId)
    }

    data class S3KitProduct(
        override val id: String,
        override val display: ShopProductDisplay,
        val kitId: String,
        val price: Int,
        override val filters: List<String>,
    ) : ShopProduct() {
        override fun action(): ShopProductAction = ShopProductAction.Purchase(price)
    }

    data class BackendKitProduct(
        override val id: String,
        override val display: ShopProductDisplay,
        val kitId: String,
        val backendUserId: String,
        val remainingAmount: Int,
    ) : ShopProduct() {
        override val filters: List<String> = emptyList()

        override fun action(): ShopProductAction = ShopProductAction.ClaimKit(kitId)
    }
}

data class ShopProductDisplay(
    val icon: ItemStack,
    val title: Component,
    val description: List<Component> = listOf(),
    val price: Int? = null,
    val countText: String? = null,
)

sealed class ShopProductAction {
    data class Purchase(val price: Int) : ShopProductAction()
    data class ClaimKit(val kitId: String) : ShopProductAction()
}
