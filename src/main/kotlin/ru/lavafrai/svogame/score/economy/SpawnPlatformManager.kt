package ru.lavafrai.svogame.score.economy

import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.phys.AABB

object SpawnPlatformManager {
    private var platforms: List<SpawnPlatform> = listOf()
    private val roundRobinIndices: MutableMap<String, Int> = mutableMapOf()
    
    /**
     * Инициализирует список платформ спавна
     * @param platforms Список платформ для использования
     */
    fun setPlatforms(platforms: List<SpawnPlatform>) {
        this.platforms = platforms
        this.roundRobinIndices.clear()
    }
    
    /**
     * Получает текущий список платформ
     * @return Список платформ
     */
    fun getPlatforms(): List<SpawnPlatform> {
        return platforms
    }
    
    /**
     * Получает следующую доступную платформу для указанных категорий
     * @param categories Список категорий платформ для поиска
     * @param server Сервер Minecraft для доступа к мирам
     * @return Результат поиска платформы
     */
    fun getNextAvailablePlatform(
        categories: List<String>,
        server: MinecraftServer
    ): SpawnPlatformResult {
        // Фильтруем платформы по категориям
        val matchingPlatforms = platforms.filter { platform ->
            categories.contains(platform.category)
        }
        
        if (matchingPlatforms.isEmpty()) {
            return SpawnPlatformResult.NoPlatforms(categories)
        }
        
        // Получаем ключ для round-robin индекса (используем отсортированный список категорий)
        val categoryKey = categories.sorted().joinToString(",")
        val startIndex = roundRobinIndices.getOrDefault(categoryKey, 0)
        
        // Проверяем платформы начиная со следующей после последней использованной
        for (i in matchingPlatforms.indices) {
            val index = (startIndex + i) % matchingPlatforms.size
            val platform = matchingPlatforms[index]
            
            // Проверяем загрузку мира
            val level = server.getLevel(platform.world)
            if (level == null) {
                continue
            }
            
            // Проверяем свободное пространство
            if (!isPlatformOccupied(platform, level)) {
                // Обновляем индекс для следующего использования
                roundRobinIndices[categoryKey] = (index + 1) % matchingPlatforms.size
                return SpawnPlatformResult.Available(platform, level)
            }
        }
        
        // Все платформы заняты
        return SpawnPlatformResult.AllOccupied(categories)
    }
    
    /**
     * Проверяет, занята ли платформа другими сущностями
     * @param platform Платформа для проверки
     * @param level Мир, в котором находится платформа
     * @return true если платформа занята, false если свободна
     */
    private fun isPlatformOccupied(
        platform: SpawnPlatform,
        level: ServerLevel
    ): Boolean {
        val entities = getEntitiesInRadius(platform, level)
        return entities.any { entity ->
            entity !is ItemEntity  // Игнорируем выброшенные предметы
        }
    }
    
    /**
     * Получает список сущностей в радиусе проверки платформы
     * @param platform Платформа для проверки
     * @param level Мир, в котором находится платформа
     * @return Список сущностей в радиусе
     */
    private fun getEntitiesInRadius(
        platform: SpawnPlatform,
        level: ServerLevel
    ): List<Entity> {
        val aabb = AABB(
            platform.x - platform.checkRadius,
            platform.y - platform.checkRadius,
            platform.z - platform.checkRadius,
            platform.x + platform.checkRadius,
            platform.y + platform.checkRadius,
            platform.z + platform.checkRadius
        )
        return level.getEntities(null, aabb)
    }
}
