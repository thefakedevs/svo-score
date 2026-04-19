package ru.lavafrai.svogame.score.client

import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import kotlin.math.atan2
import kotlin.math.sqrt

object CasinoOpeningLookController {
    fun lookAt(target: Vec3) {
        val player = Minecraft.getInstance().player ?: return
        val targetRot = targetRotation(player.eyePosition, target)

        player.yRot = targetRot.yaw
        player.yHeadRot = player.yRot
        player.yBodyRot = player.yRot
        player.xRot = targetRot.pitch.coerceIn(-90.0f, 90.0f)
    }

    private fun targetRotation(from: Vec3, target: Vec3): RotationTarget {
        val dx = target.x - from.x
        val dy = target.y - from.y
        val dz = target.z - from.z
        val horizontal = sqrt(dx * dx + dz * dz)
        val yaw = Math.toDegrees(atan2(dz, dx)).toFloat() - 90.0f
        val pitch = -Math.toDegrees(atan2(dy, horizontal)).toFloat()
        return RotationTarget(yaw, pitch)
    }

    private data class RotationTarget(
        val yaw: Float,
        val pitch: Float,
    )
}
