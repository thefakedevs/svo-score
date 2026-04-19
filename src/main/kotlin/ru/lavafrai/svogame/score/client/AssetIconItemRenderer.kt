package ru.lavafrai.svogame.score.client

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import org.joml.Matrix3f
import org.joml.Matrix4f

object AssetIconItemRenderer : BlockEntityWithoutLevelRenderer(
    Minecraft.getInstance().blockEntityRenderDispatcher,
    Minecraft.getInstance().entityModels,
) {
    override fun renderByItem(
        stack: ItemStack,
        displayContext: ItemDisplayContext,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource,
        packedLight: Int,
        packedOverlay: Int,
    ) {
        when (val state = ClientAssetIconCache.getOrSchedule(stack)) {
            AssetIconState.Loading -> renderTexture(ClientAssetIconCache.loadingTexture, poseStack, bufferSource, packedOverlay)
            is AssetIconState.Ready -> renderTexture(state.texture, poseStack, bufferSource, packedOverlay)
            AssetIconState.Failed -> renderTexture(ClientAssetIconCache.missingTexture, poseStack, bufferSource, packedOverlay)
        }
    }

    private fun renderTexture(
        texture: ResourceLocation,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource,
        packedOverlay: Int,
    ) {
        poseStack.pushPose()
        val pose = poseStack.last()
        val matrix = pose.pose()
        val normal = pose.normal()
        val buffer = bufferSource.getBuffer(RenderType.entityTranslucentEmissive(texture))
        val light = LightTexture.FULL_BRIGHT
        vertex(buffer, matrix, normal, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, light, packedOverlay)
        vertex(buffer, matrix, normal, 1.0f, 1.0f, 0.0f, 1.0f, 0.0f, light, packedOverlay)
        vertex(buffer, matrix, normal, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f, light, packedOverlay)
        vertex(buffer, matrix, normal, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, light, packedOverlay)
        poseStack.popPose()
    }

    private fun vertex(
        buffer: com.mojang.blaze3d.vertex.VertexConsumer,
        matrix: Matrix4f,
        normal: Matrix3f,
        x: Float,
        y: Float,
        z: Float,
        u: Float,
        v: Float,
        packedLight: Int,
        packedOverlay: Int,
    ) {
        buffer.vertex(matrix, x, y, z)
            .color(255, 255, 255, 255)
            .uv(u, v)
            .overlayCoords(packedOverlay)
            .uv2(packedLight)
            .normal(normal, 0.0f, 0.0f, 1.0f)
            .endVertex()
    }

}
