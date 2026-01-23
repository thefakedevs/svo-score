package ru.lavafrai.svogame.score.gui

sealed class ShopTransactionResult {
    abstract val id: Int
    
    // Простые результаты (object-подтипы)
    object SUCCESS : ShopTransactionResult() {
        override val id: Int = 1
    }
    
    object NOT_ENOUGH_MONEY : ShopTransactionResult() {
        override val id: Int = 2
    }
    
    object NO_SPACE : ShopTransactionResult() {
        override val id: Int = 3
    }
    
    object PERMISSION_DENIED : ShopTransactionResult() {
        override val id: Int = 4
    }
    
    object WORLD_NOT_LOADED : ShopTransactionResult() {
        override val id: Int = 5
    }
    
    object ENTITY_SPAWN_FAILED : ShopTransactionResult() {
        override val id: Int = 6
    }
    
    // Результаты с данными (data class подтипы)
    data class EntitySpawned(
        val platformName: String,
        val entityName: String
    ) : ShopTransactionResult() {
        override val id: Int = 7
    }
    
    data class SPAWN_PLATFORM_OCCUPIED(
        val categories: List<String>
    ) : ShopTransactionResult() {
        override val id: Int = 8
    }
    
    data class NO_SPAWN_PLATFORMS(
        val categories: List<String>
    ) : ShopTransactionResult() {
        override val id: Int = 9
    }

    companion object {
        fun fromId(id: Int): ShopTransactionResult? {
            return when (id) {
                1 -> SUCCESS
                2 -> NOT_ENOUGH_MONEY
                3 -> NO_SPACE
                4 -> PERMISSION_DENIED
                5 -> WORLD_NOT_LOADED
                6 -> ENTITY_SPAWN_FAILED
                // Note: data classes with parameters cannot be reconstructed from ID alone
                // They should be handled differently in the serialization layer
                else -> null
            }
        }
    }
}

