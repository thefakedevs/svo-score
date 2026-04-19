package ru.lavafrai.svogame.score.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.ItemRenderer
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.RenderLevelStageEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import org.joml.Matrix4f
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.shop.CasinoOpeningPhase
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Mod.EventBusSubscriber(modid = SvoShopMod.MODID, value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.FORGE)
object CasinoOpeningWorldRenderer {
    private const val PIXEL_SCALE = 0.025f
    private const val MIN_DISTANCE_SCALE = 0.75f
    private const val MAX_DISTANCE_SCALE = 1.65f
    private const val REEL_VISIBLE_ITEMS = 9
    private const val ITEM_SPACING = 24
    private const val STOP_DURATION = 5_500.0
    private val whiteTexture: ResourceLocation by lazy { registerWhiteTexture() }

    @SubscribeEvent
    fun onRenderLevel(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return
        }
        val minecraft = Minecraft.getInstance()
        val level = minecraft.level ?: return
        val dimension = level.dimension().location()
        val camera = minecraft.gameRenderer.mainCamera
        val cameraPos = camera.position
        val buffer = minecraft.renderBuffers().bufferSource()
        val openings = CasinoOpeningClientState.active()
            .filter { it.snapshot.dimension == dimension }
        if (openings.isEmpty()) {
            return
        }

        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableDepthTest()
        openings.forEach { opening ->
            val pos = opening.snapshot.pos
            val anchorX = pos.x + 0.5
            val anchorY = pos.y + 2.35
            val anchorZ = pos.z + 0.5
            val distance = cameraPos.distanceTo(net.minecraft.world.phys.Vec3(anchorX, anchorY, anchorZ)).toFloat()
            val distanceScale = (distance / 10.0f).coerceIn(MIN_DISTANCE_SCALE, MAX_DISTANCE_SCALE)
            val poseStack = PoseStack()

            poseStack.pushPose()
            poseStack.translate(anchorX - cameraPos.x, anchorY - cameraPos.y, anchorZ - cameraPos.z)
            poseStack.mulPose(camera.rotation())
            poseStack.scale(-PIXEL_SCALE * distanceScale, -PIXEL_SCALE * distanceScale, PIXEL_SCALE * distanceScale)
            renderOpening(opening, poseStack, buffer, minecraft.font, minecraft.itemRenderer)
            poseStack.popPose()
        }
        buffer.endBatch()
        RenderSystem.enableDepthTest()
    }

    private fun renderOpening(
        opening: ClientOpening,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        font: Font,
        itemRenderer: ItemRenderer,
    ) {
        val snapshot = opening.snapshot
        val now = opening.estimatedServerNow(Util.getMillis())
        val title = Component.literal("${snapshot.openerName.string} opens a case")
        renderPanel(poseStack, buffer, -126.0f, -82.0f, 252.0f, 148.0f, 0xDD101014.toInt())
        renderPanel(poseStack, buffer, -120.0f, -52.0f, 240.0f, 30.0f, 0xAA000000.toInt())
        drawCentered(font, poseStack, buffer, title, -72, 0xFFFFFFFF.toInt())

        renderReel(opening, poseStack, buffer, itemRenderer, now)

        if (snapshot.phase == CasinoOpeningPhase.REVEAL || snapshot.phase == CasinoOpeningPhase.FADING) {
            val result = snapshot.result ?: return
            val revealProgress = if (snapshot.fadeAtMillis > 0L) {
                ((now - snapshot.revealAtMillis).toFloat() / max(1L, snapshot.fadeAtMillis - snapshot.revealAtMillis)).coerceIn(0.0f, 1.0f)
            } else {
                0.0f
            }
            val scale = 1.0f + 0.8f * easeOutCubic(revealProgress)
            poseStack.pushPose()
            poseStack.translate(0.0f, -4.0f, 0.0f)
            poseStack.scale(scale, scale, scale)
            renderIcon(result.icon, poseStack, buffer, itemRenderer, -8, -8, 16)
            poseStack.popPose()
            drawCentered(font, poseStack, buffer, result.name, 28, 0xFFFFF28A.toInt())
            result.duplicateText?.let { drawCentered(font, poseStack, buffer, it, 40, 0xFFFFFF66.toInt()) }
            result.compensationText?.let { drawCentered(font, poseStack, buffer, it, 52, 0xFF8CFF9B.toInt()) }
        }
    }

    private fun renderReel(
        opening: ClientOpening,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        itemRenderer: ItemRenderer,
        now: Long,
    ) {
        val snapshot = opening.snapshot
        val items = snapshot.reelItems
        if (items.isEmpty()) {
            return
        }

        val centerX = 0.0
        val rawOffset = if (snapshot.resultAtMillis > 0L && now >= snapshot.resultAtMillis) {
            val progress = ((now - snapshot.resultAtMillis) / STOP_DURATION).coerceIn(0.0, 1.0)
            val eased = easeOutCubic(progress.toFloat()).toDouble()
            val targetOffset = snapshot.winnerIndex * ITEM_SPACING.toDouble()
            targetOffset * eased
        } else {
            ((now - snapshot.startedAtMillis) / 18.0) % (items.size * ITEM_SPACING)
        }

        val centerIndex = floor(rawOffset / ITEM_SPACING).toInt()
        val start = centerIndex - REEL_VISIBLE_ITEMS / 2
        for (slot in 0 until REEL_VISIBLE_ITEMS) {
            val itemIndex = Math.floorMod(start + slot, items.size)
            val x = ((start + slot) * ITEM_SPACING - rawOffset + centerX).toInt()
            renderIcon(items[itemIndex].icon, poseStack, buffer, itemRenderer, x - 8, -42, 16)
        }

        renderTriangle(poseStack, buffer, 0.0f, -18.0f, 8.0f, 0xFFFF5555.toInt())
    }

    private fun renderIcon(
        stack: ItemStack,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        itemRenderer: ItemRenderer,
        x: Int,
        y: Int,
        size: Int,
    ) {
        if (renderAssetIcon(stack, poseStack, buffer, x, y, size)) {
            return
        }

        poseStack.pushPose()
        poseStack.translate(x.toFloat(), y.toFloat(), 0.0f)
        poseStack.scale(size.toFloat(), size.toFloat(), size.toFloat())
        itemRenderer.renderStatic(
            stack,
            ItemDisplayContext.GUI,
            LightTexture.FULL_BRIGHT,
            OverlayTexture.NO_OVERLAY,
            poseStack,
            buffer,
            Minecraft.getInstance().level,
            0,
        )
        poseStack.popPose()
    }

    private fun renderAssetIcon(
        stack: ItemStack,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        x: Int,
        y: Int,
        size: Int,
    ): Boolean {
        val state = ClientAssetIconCache.getOrSchedule(stack)
        val texture = when (state) {
            AssetIconState.Loading -> ClientAssetIconCache.loadingTexture
            is AssetIconState.Ready -> state.texture
            AssetIconState.Failed -> ClientAssetIconCache.missingTexture
        }
        renderTexturedQuad(texture, poseStack, buffer, x.toFloat(), y.toFloat(), size.toFloat(), size.toFloat(), 0xFFFFFFFF.toInt())
        return true
    }

    private fun renderPanel(
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Int,
    ) {
        renderTexturedQuad(whiteTexture, poseStack, buffer, x, y, width, height, color)
    }

    private fun renderTriangle(
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        centerX: Float,
        y: Float,
        size: Float,
        color: Int,
    ) {
        val consumer = buffer.getBuffer(RenderType.entityTranslucentEmissive(whiteTexture))
        val matrix = poseStack.last().pose()
        val normal = poseStack.last().normal()
        vertex(consumer, matrix, normal, centerX, y, 0.0f, 0.5f, 0.0f, color)
        vertex(consumer, matrix, normal, centerX + size, y + size, 0.0f, 1.0f, 1.0f, color)
        vertex(consumer, matrix, normal, centerX - size, y + size, 0.0f, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, centerX, y, 0.0f, 0.5f, 0.0f, color)
        vertex(consumer, matrix, normal, centerX - size, y + size, 0.0f, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, centerX + size, y + size, 0.0f, 1.0f, 1.0f, color)
    }

    private fun renderTexturedQuad(
        texture: ResourceLocation,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Int,
    ) {
        val consumer = buffer.getBuffer(RenderType.entityTranslucentEmissive(texture))
        val matrix = poseStack.last().pose()
        val normal = poseStack.last().normal()
        vertex(consumer, matrix, normal, x, y + height, 0.0f, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, x + width, y + height, 0.0f, 1.0f, 1.0f, color)
        vertex(consumer, matrix, normal, x + width, y, 0.0f, 1.0f, 0.0f, color)
        vertex(consumer, matrix, normal, x, y, 0.0f, 0.0f, 0.0f, color)
        vertex(consumer, matrix, normal, x, y + height, 0.0f, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, x, y, 0.0f, 0.0f, 0.0f, color)
        vertex(consumer, matrix, normal, x + width, y, 0.0f, 1.0f, 0.0f, color)
        vertex(consumer, matrix, normal, x + width, y + height, 0.0f, 1.0f, 1.0f, color)
    }

    private fun vertex(
        consumer: VertexConsumer,
        matrix: Matrix4f,
        normal: org.joml.Matrix3f,
        x: Float,
        y: Float,
        z: Float,
        u: Float,
        v: Float,
        color: Int,
    ) {
        consumer.vertex(matrix, x, y, z)
            .color(color ushr 16 and 255, color ushr 8 and 255, color and 255, color ushr 24 and 255)
            .uv(u, v)
            .overlayCoords(OverlayTexture.NO_OVERLAY)
            .uv2(LightTexture.FULL_BRIGHT)
            .normal(normal, 0.0f, 0.0f, 1.0f)
            .endVertex()
    }

    private fun drawCentered(
        font: Font,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        text: Component,
        y: Int,
        color: Int,
    ) {
        val width = font.width(text)
        font.drawInBatch(
            text,
            (-width / 2).toFloat(),
            y.toFloat(),
            color,
            true,
            poseStack.last().pose(),
            buffer,
            Font.DisplayMode.NORMAL,
            0,
            LightTexture.FULL_BRIGHT,
        )
    }

    private fun easeOutCubic(value: Float): Float {
        return 1.0f - (1.0f - value).pow(3)
    }

    private fun registerWhiteTexture(): ResourceLocation {
        val image = NativeImage(1, 1, false)
        image.setPixelRGBA(0, 0, 0xFFFFFFFF.toInt())
        return Minecraft.getInstance().textureManager.register(
            "${SvoShopMod.MODID}_opening_white",
            DynamicTexture(image),
        )
    }
}
