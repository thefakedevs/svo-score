package ru.lavafrai.svogame.score.economy

data class ShopConfig(
    val tabs: List<ShopTabConfig> = listOf(),
    val spawnPlatforms: List<SpawnPlatformConfig> = listOf()
)

data class ShopTabConfig(
    val id: String,
    val name: String,
    val icon: String,
    val filters: List<String> = listOf(),
    val products: List<ShopProductConfig>
)

data class ShopProductConfig(
    val type: String,  // "item" или "entity"
    
    // Поля для типа "item"
    val item: String? = null,
    val count: Int = 1,
    
    // Поля для типа "entity"
    val entityType: String? = null,
    val displayItem: String? = null,
    val displayCount: Int = 1,
    val spawnCategories: List<String> = listOf(),
    
    // Общие поля
    val price: Int,
    val filters: List<String> = listOf(),
    val nbt: String? = null,
    val lore: List<String> = listOf(),
    val displayName: String? = null  // Отображаемое имя товара
)

data class SpawnPlatformConfig(
    val name: String,
    val category: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val world: String,
    val checkRadius: Double = 3.0,
    val yaw: Float = 0.0f
)
