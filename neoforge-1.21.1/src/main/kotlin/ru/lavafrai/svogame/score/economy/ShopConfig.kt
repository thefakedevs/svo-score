package ru.lavafrai.svogame.score.economy

data class ShopConfig(
    val tabs: List<ShopTabConfig>? = listOf(),
    val spawnPlatforms: List<SpawnPlatformConfig>? = listOf(),
)

data class ShopTabConfig(
    val id: String,
    val name: String,
    val icon: String,
    val placement: String? = null,
    val filters: List<String>? = listOf(),
    val products: List<ShopProductConfig>? = listOf(),
    val showItemTooltip: Boolean? = null,
    val iconNbt: String? = null,
)

data class ShopProductConfig(
    val id: String? = null,
    val type: String,
    val item: String? = null,
    val count: Int = 1,
    val entityType: String? = null,
    val displayItem: String? = null,
    val displayCount: Int = 1,
    val spawnCategories: List<String>? = listOf(),
    val price: Int = 0,
    val filters: List<String>? = listOf(),
    val nbt: String? = null,
    val grantNbt: String? = null,
    val displayNbt: String? = null,
    val lore: List<String>? = listOf(),
    val displayLore: List<String>? = listOf(),
    val grantLore: List<String>? = listOf(),
    val displayName: String? = null,
    val grantDisplayName: String? = null,
    val kitId: String? = null,
    val items: List<ShopKitEntry>? = null,
    val showDisplayCount: Boolean = false,
    val displayCountText: String? = null,
    val oncePerLife: Boolean = false,
    val showItemTooltip: Boolean? = null,
)

data class ShopKitEntry(
    val slot: String,
    val item: String,
    val count: Int? = null,
    val nbt: String? = null,
)

data class SpawnPlatformConfig(
    val name: String,
    val category: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val world: String,
    val checkRadius: Double = 3.0,
    val yaw: Float = 0.0f,
)
