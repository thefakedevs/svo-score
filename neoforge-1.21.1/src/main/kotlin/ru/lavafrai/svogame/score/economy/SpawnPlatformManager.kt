package ru.lavafrai.svogame.score.economy

import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.phys.AABB

object SpawnPlatformManager {
    private var platforms: List<SpawnPlatform> = emptyList()
    private val roundRobinIndices = mutableMapOf<String, Int>()

    fun setPlatforms(platforms: List<SpawnPlatform>) {
        this.platforms = platforms
        roundRobinIndices.clear()
    }

    fun getPlatforms(): List<SpawnPlatform> = platforms

    fun getNextAvailablePlatform(categories: List<String>, server: MinecraftServer): SpawnPlatformResult {
        val matchingPlatforms = platforms.filter { it.category in categories }
        if (matchingPlatforms.isEmpty()) {
            return SpawnPlatformResult.NoPlatforms(categories)
        }

        val categoryKey = categories.sorted().joinToString(",")
        val startIndex = roundRobinIndices.getOrDefault(categoryKey, 0)
        var missingWorldPlatform: SpawnPlatform? = null

        for (offset in matchingPlatforms.indices) {
            val index = (startIndex + offset) % matchingPlatforms.size
            val platform = matchingPlatforms[index]
            val level = server.getLevel(platform.world)
            if (level == null) {
                missingWorldPlatform = platform
                continue
            }

            if (!isPlatformOccupied(platform, level)) {
                roundRobinIndices[categoryKey] = (index + 1) % matchingPlatforms.size
                return SpawnPlatformResult.Available(platform, level)
            }
        }

        return if (missingWorldPlatform != null && matchingPlatforms.all { server.getLevel(it.world) == null }) {
            SpawnPlatformResult.WorldNotLoaded(missingWorldPlatform.world)
        } else {
            SpawnPlatformResult.AllOccupied(categories)
        }
    }

    private fun isPlatformOccupied(platform: SpawnPlatform, level: ServerLevel): Boolean {
        return getEntitiesInRadius(platform, level).any { entity -> entity !is ItemEntity }
    }

    private fun getEntitiesInRadius(platform: SpawnPlatform, level: ServerLevel): List<Entity> {
        val aabb = AABB(
            platform.x - platform.checkRadius,
            platform.y - platform.checkRadius,
            platform.z - platform.checkRadius,
            platform.x + platform.checkRadius,
            platform.y + platform.checkRadius,
            platform.z + platform.checkRadius,
        )
        return level.getEntities(null, aabb)
    }
}
