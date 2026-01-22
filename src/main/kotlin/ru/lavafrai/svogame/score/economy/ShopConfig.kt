package ru.lavafrai.svogame.score.economy

data class ShopConfig(
    val tabs: List<ShopTabConfig> = listOf()
)

data class ShopTabConfig(
    val id: String,
    val name: String,
    val icon: String,
    val filters: List<String> = listOf(),
    val items: List<ShopItemConfig>
)

data class ShopItemConfig(
    val item: String,
    val count: Int = 1,
    val price: Int,
    val filters: List<String> = listOf(),
    val nbt: String? = null,
    val lore: List<String> = listOf()
)
