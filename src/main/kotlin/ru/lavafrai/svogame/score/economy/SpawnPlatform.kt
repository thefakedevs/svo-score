package ru.lavafrai.svogame.score.economy

import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.Level

data class SpawnPlatform(
    val name: String,
    val category: String,
    val x: Double,
    val y: Double,
    val z: Double,
    val world: ResourceKey<Level>,
    val checkRadius: Double = 3.0,
    val yaw: Float = 0.0f
) {
    companion object {
        /**
         * Создает SpawnPlatform из ResourceLocation для мира
         */
        fun create(
            name: String,
            category: String,
            x: Double,
            y: Double,
            z: Double,
            worldLocation: ResourceLocation,
            checkRadius: Double = 3.0,
            yaw: Float = 0.0f
        ): SpawnPlatform {
            return SpawnPlatform(
                name = name,
                category = category,
                x = x,
                y = y,
                z = z,
                world = ResourceKey.create(Registries.DIMENSION, worldLocation),
                checkRadius = checkRadius,
                yaw = yaw
            )
        }
    }
}
