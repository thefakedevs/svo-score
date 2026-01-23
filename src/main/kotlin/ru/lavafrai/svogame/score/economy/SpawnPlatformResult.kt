package ru.lavafrai.svogame.score.economy

import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.Level

sealed class SpawnPlatformResult {
    data class Available(
        val platform: SpawnPlatform,
        val level: ServerLevel
    ) : SpawnPlatformResult()
    
    data class AllOccupied(
        val categories: List<String>
    ) : SpawnPlatformResult()
    
    data class NoPlatforms(
        val categories: List<String>
    ) : SpawnPlatformResult()
    
    data class WorldNotLoaded(
        val worldName: ResourceKey<Level>
    ) : SpawnPlatformResult()
}
