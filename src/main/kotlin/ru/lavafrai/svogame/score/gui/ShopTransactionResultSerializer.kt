package ru.lavafrai.svogame.score.gui

/**
 * Сериализатор для результатов транзакций магазина.
 * Преобразует ShopTransactionResult в строковое представление и обратно.
 */
object ShopTransactionResultSerializer {
    
    /**
     * Сериализует результат транзакции в строку
     * Формат: "TYPE|param1|param2|..."
     * 
     * @param result Результат транзакции для сериализации
     * @return Строковое представление результата
     */
    fun serialize(result: ShopTransactionResult): String {
        return when (result) {
            ShopTransactionResult.SUCCESS -> "SUCCESS"
            ShopTransactionResult.NOT_ENOUGH_MONEY -> "NOT_ENOUGH_MONEY"
            ShopTransactionResult.NO_SPACE -> "NO_SPACE"
            ShopTransactionResult.PERMISSION_DENIED -> "PERMISSION_DENIED"
            ShopTransactionResult.WORLD_NOT_LOADED -> "WORLD_NOT_LOADED"
            ShopTransactionResult.ENTITY_SPAWN_FAILED -> "ENTITY_SPAWN_FAILED"
            is ShopTransactionResult.EntitySpawned -> 
                "ENTITY_SPAWNED|${result.platformName}|${result.entityName}"
            is ShopTransactionResult.SPAWN_PLATFORM_OCCUPIED -> 
                "SPAWN_PLATFORM_OCCUPIED|${result.categories.joinToString(",")}"
            is ShopTransactionResult.NO_SPAWN_PLATFORMS -> 
                "NO_SPAWN_PLATFORMS|${result.categories.joinToString(",")}"
        }
    }
    
    /**
     * Десериализует строку обратно в результат транзакции
     * 
     * @param serialized Строковое представление результата
     * @return Результат транзакции или null если формат некорректен
     */
    fun deserialize(serialized: String): ShopTransactionResult? {
        val parts = serialized.split("|")
        if (parts.isEmpty()) return null
        
        return when (parts[0]) {
            "SUCCESS" -> ShopTransactionResult.SUCCESS
            "NOT_ENOUGH_MONEY" -> ShopTransactionResult.NOT_ENOUGH_MONEY
            "NO_SPACE" -> ShopTransactionResult.NO_SPACE
            "PERMISSION_DENIED" -> ShopTransactionResult.PERMISSION_DENIED
            "WORLD_NOT_LOADED" -> ShopTransactionResult.WORLD_NOT_LOADED
            "ENTITY_SPAWN_FAILED" -> ShopTransactionResult.ENTITY_SPAWN_FAILED
            "ENTITY_SPAWNED" -> {
                if (parts.size < 3) return null
                ShopTransactionResult.EntitySpawned(
                    platformName = parts[1],
                    entityName = parts[2]
                )
            }
            "SPAWN_PLATFORM_OCCUPIED" -> {
                if (parts.size < 2) return null
                val categories = if (parts[1].isEmpty()) emptyList() else parts[1].split(",")
                ShopTransactionResult.SPAWN_PLATFORM_OCCUPIED(categories)
            }
            "NO_SPAWN_PLATFORMS" -> {
                if (parts.size < 2) return null
                val categories = if (parts[1].isEmpty()) emptyList() else parts[1].split(",")
                ShopTransactionResult.NO_SPAWN_PLATFORMS(categories)
            }
            else -> null
        }
    }
}
