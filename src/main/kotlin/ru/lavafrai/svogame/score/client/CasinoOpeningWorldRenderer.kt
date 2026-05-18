package ru.lavafrai.svogame.score.client

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.ItemRenderer
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.RenderLevelStageEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import org.joml.Matrix4f
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.items.NetworkAssetIconItem
import ru.lavafrai.svogame.score.shop.CasinoOpeningPhase
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

@Mod.EventBusSubscriber(modid = SvoShopMod.MODID, value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.FORGE)
object CasinoOpeningWorldRenderer {
    private object WorldLayout {
        const val ANCHOR_X = 0.5
        const val ANCHOR_Y = 3.35
        const val ANCHOR_Z = 0.5
        const val PIXEL_SCALE = 0.025f
        const val MIN_DISTANCE_SCALE = 0.75f
        const val MAX_DISTANCE_SCALE = 1.65f
    }

    private object PanelLayout {
        const val X = -126.0f
        const val Y = -82.0f
        const val WIDTH = 252.0f
        const val HEIGHT = 148.0f
        const val COLOR = 0xDD101014.toInt()

        const val REEL_BACKGROUND_X = X
        const val REEL_BACKGROUND_Y = -52.0f
        const val REEL_BACKGROUND_WIDTH = WIDTH
        const val REEL_BACKGROUND_HEIGHT = 30.0f
        const val REEL_BACKGROUND_COLOR = 0x00101014.toInt()

        const val TITLE_Y = -72
        const val TEXT_COLOR = 0xFFFFFFFF.toInt()
    }

    private object LayerLayout {
        const val PANEL_Z = 0.08f
        const val REEL_BACKGROUND_Z = 0.06f
        const val ICON_Z = -0.04f
        const val TEXT_Z = -0.08f
        const val POINTER_Z = -0.10f
    }

    private object ReelLayout {
        const val VISIBLE_ITEMS = 5
        const val BUFFER_ITEMS = 2
        const val ITEM_SPACING = 40
        const val ICON_SIZE = 28.0f
        const val ICON_Y = -51.0f

        const val SPIN_STEP_MILLIS = 18.0
        const val WINNER_SCALE_BONUS = 0.85f
        const val MIN_DRAW_ALPHA = 0.02f
        const val EDGE_FADE_WIDTH = 34.0f

        const val POINTER_X = 0.0f
        const val POINTER_Y = -18.0f
        const val POINTER_SIZE = 8.0f
        const val POINTER_COLOR = 0xFFFF5555.toInt()
        const val POINTER_FADE_DURATION_MILLIS = 800.0
    }

    private object ResultLayout {
        const val NAME_Y = 28
        const val RARITY_Y = 40
        const val LINE_STEP = 12

        const val COMMON_COLOR = 0xFFB8B8B8.toInt()
        const val RARE_COLOR = 0xFF55A7FF.toInt()
        const val LEGENDARY_COLOR = 0xFFFFB43C.toInt()
    }

    private val whiteTexture: ResourceLocation by lazy { registerWhiteTexture() }

    @SubscribeEvent
    fun onRenderLevel(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return
        }

        val minecraft = Minecraft.getInstance()
        val level = minecraft.level ?: return
        val dimension = level.dimension().location()
        val openings = CasinoOpeningClientState.active()
            .filter { it.snapshot.dimension == dimension }
        if (openings.isEmpty()) {
            return
        }

        val buffer = minecraft.renderBuffers().bufferSource()
        beginOverlayRender()
        openings.forEach { opening ->
            renderOpeningAtBlock(opening, minecraft, buffer)
        }
        buffer.endBatch()
        endOverlayRender()
    }

    private fun renderOpeningAtBlock(
        opening: ClientOpening,
        minecraft: Minecraft,
        buffer: MultiBufferSource.BufferSource,
    ) {
        val camera = minecraft.gameRenderer.mainCamera
        val cameraPos = camera.position
        val anchor = opening.anchor()
        val distance = cameraPos.distanceTo(anchor).toFloat()
        val distanceScale = (distance / 10.0f).coerceIn(
            WorldLayout.MIN_DISTANCE_SCALE,
            WorldLayout.MAX_DISTANCE_SCALE,
        )

        val poseStack = PoseStack()
        poseStack.pushPose()
        poseStack.translate(anchor.x - cameraPos.x, anchor.y - cameraPos.y, anchor.z - cameraPos.z)
        poseStack.mulPose(camera.rotation())
        poseStack.scale(
            -WorldLayout.PIXEL_SCALE * distanceScale,
            -WorldLayout.PIXEL_SCALE * distanceScale,
            WorldLayout.PIXEL_SCALE * distanceScale,
        )
        renderOpening(opening, RenderContext(poseStack, buffer, minecraft.font, minecraft.itemRenderer))
        poseStack.popPose()
    }

    private fun renderOpening(opening: ClientOpening, context: RenderContext) {
        val snapshot = opening.snapshot
        val now = opening.estimatedServerNow(Util.getMillis())

        renderPanel(context, PanelLayout.X, PanelLayout.Y, PanelLayout.WIDTH, PanelLayout.HEIGHT, PanelLayout.COLOR, LayerLayout.PANEL_Z)
        renderPanel(
            context,
            PanelLayout.REEL_BACKGROUND_X,
            PanelLayout.REEL_BACKGROUND_Y,
            PanelLayout.REEL_BACKGROUND_WIDTH,
            PanelLayout.REEL_BACKGROUND_HEIGHT,
            PanelLayout.REEL_BACKGROUND_COLOR,
            LayerLayout.REEL_BACKGROUND_Z,
        )
        context.buffer.endBatch()
        drawCentered(
            context,
            Component.translatable("gui.svoshop.casino.opening.title", snapshot.openerName),
            PanelLayout.TITLE_Y,
            PanelLayout.TEXT_COLOR,
        )

        renderReel(opening, context, now)
        renderResultText(opening, context)
    }

    private fun renderReel(opening: ClientOpening, context: RenderContext, now: Long) {
        val snapshot = opening.snapshot
        val items = snapshot.reelItems
        if (items.isEmpty()) {
            return
        }

        val state = ReelState.from(opening, now)
        val renderStart = state.centerIndex - ReelLayout.VISIBLE_ITEMS / 2 - ReelLayout.BUFFER_ITEMS
        val renderCount = ReelLayout.VISIBLE_ITEMS + ReelLayout.BUFFER_ITEMS * 2
        val reelClip = ClipRect(
            left = PanelLayout.REEL_BACKGROUND_X,
            top = PanelLayout.REEL_BACKGROUND_Y,
            right = PanelLayout.REEL_BACKGROUND_X + PanelLayout.REEL_BACKGROUND_WIDTH,
            bottom = PanelLayout.REEL_BACKGROUND_Y + PanelLayout.REEL_BACKGROUND_HEIGHT,
        )

        for (slot in 0 until renderCount) {
            val logicalIndex = renderStart + slot
            val itemIndex = Math.floorMod(logicalIndex, items.size)
            val itemState = state.item(logicalIndex)
            val edgeFadeAlpha = if (itemState.clipToReel) {
                reelClip.edgeFadeAlpha(itemState.centerX, ReelLayout.EDGE_FADE_WIDTH)
            } else {
                1.0f
            }
            val alpha = itemState.alpha * edgeFadeAlpha
            if (alpha <= ReelLayout.MIN_DRAW_ALPHA) {
                continue
            }

            renderIcon(
                items[itemIndex].icon,
                context,
                itemState.left,
                itemState.top,
                itemState.size,
                alpha,
                reelClip.takeIf { itemState.clipToReel },
            )
        }

        renderTriangle(
            context,
            ReelLayout.POINTER_X,
            ReelLayout.POINTER_Y,
            ReelLayout.POINTER_SIZE,
            withAlpha(ReelLayout.POINTER_COLOR, state.pointerAlpha),
        )
    }

    private fun renderResultText(opening: ClientOpening, context: RenderContext) {
        val snapshot = opening.snapshot
        if (snapshot.phase != CasinoOpeningPhase.REVEAL && snapshot.phase != CasinoOpeningPhase.FADING) {
            return
        }

        val result = snapshot.result ?: return
        val isDuplicate = result.duplicateText != null
        drawCentered(context, result.name, ResultLayout.NAME_Y, PanelLayout.TEXT_COLOR)
        var nextLineY = ResultLayout.RARITY_Y
        if (isDuplicate) {
            result.duplicateText?.let {
                drawCentered(context, it, nextLineY, PanelLayout.TEXT_COLOR)
                nextLineY += ResultLayout.LINE_STEP
            }
            result.compensationText?.let {
                drawCentered(context, it, nextLineY, PanelLayout.TEXT_COLOR)
            }
            return
        }

        result.rarity?.let { rarity ->
            drawCentered(
                context,
                Component.translatable("gui.svoshop.casino.opening.rarity.$rarity"),
                nextLineY,
                rarityColor(rarity),
            )
            nextLineY += ResultLayout.LINE_STEP
        }
        result.duplicateText?.let {
            drawCentered(context, it, nextLineY, PanelLayout.TEXT_COLOR)
            nextLineY += ResultLayout.LINE_STEP
        }
        result.compensationText?.let {
            drawCentered(context, it, nextLineY, PanelLayout.TEXT_COLOR)
        }
    }

    private fun renderIcon(
        stack: ItemStack,
        context: RenderContext,
        x: Float,
        y: Float,
        size: Float,
        alpha: Float,
        clip: ClipRect? = null,
    ) {
        if (renderAssetIcon(stack, context, x, y, size, alpha, clip)) {
            return
        }

        context.poseStack.pushPose()
        context.poseStack.translate(x, y, LayerLayout.ICON_Z)
        context.poseStack.scale(size, size, size)
        Lighting.setupForFlatItems()
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, alpha)
        context.itemRenderer.renderStatic(
            stack,
            ItemDisplayContext.GUI,
            LightTexture.FULL_BRIGHT,
            OverlayTexture.NO_OVERLAY,
            context.poseStack,
            context.buffer,
            Minecraft.getInstance().level,
            0,
        )
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f)
        Lighting.setupFor3DItems()
        context.poseStack.popPose()
    }

    private fun renderAssetIcon(
        stack: ItemStack,
        context: RenderContext,
        x: Float,
        y: Float,
        size: Float,
        alpha: Float,
        clip: ClipRect? = null,
    ): Boolean {
        if (NetworkAssetIconItem.iconTag(stack) == null) {
            return false
        }

        val state = ClientAssetIconCache.getOrSchedule(stack)
        val texture = when (state) {
            AssetIconState.Loading -> ClientAssetIconCache.loadingTexture
            is AssetIconState.Ready -> state.texture
            AssetIconState.Failed -> ClientAssetIconCache.missingTexture
        }
        renderTexturedQuad(context, texture, x, y, size, size, withAlpha(0x00FFFFFF, alpha), clip, LayerLayout.ICON_Z)
        return true
    }

    private fun renderPanel(context: RenderContext, x: Float, y: Float, width: Float, height: Float, color: Int, z: Float) {
        renderTexturedQuad(context, whiteTexture, x, y, width, height, color, z = z)
    }

    private fun renderTriangle(context: RenderContext, centerX: Float, y: Float, size: Float, color: Int) {
        val consumer = context.buffer.getBuffer(RenderType.entityTranslucentEmissive(whiteTexture))
        val matrix = context.poseStack.last().pose()
        val normal = context.poseStack.last().normal()
        vertex(consumer, matrix, normal, centerX, y, LayerLayout.POINTER_Z, 0.5f, 0.0f, color)
        vertex(consumer, matrix, normal, centerX + size, y + size, LayerLayout.POINTER_Z, 1.0f, 1.0f, color)
        vertex(consumer, matrix, normal, centerX - size, y + size, LayerLayout.POINTER_Z, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, centerX, y, LayerLayout.POINTER_Z, 0.5f, 0.0f, color)
        vertex(consumer, matrix, normal, centerX - size, y + size, LayerLayout.POINTER_Z, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, centerX + size, y + size, LayerLayout.POINTER_Z, 1.0f, 1.0f, color)
    }

    private fun renderTexturedQuad(
        context: RenderContext,
        texture: ResourceLocation,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Int,
        clip: ClipRect? = null,
        z: Float = 0.0f,
    ) {
        if (clip != null) {
            renderTexturedQuadClipped(context, texture, x, y, width, height, color, clip, z)
            return
        }

        val consumer = context.buffer.getBuffer(RenderType.entityTranslucentEmissive(texture))
        val matrix = context.poseStack.last().pose()
        val normal = context.poseStack.last().normal()
        vertex(consumer, matrix, normal, x, y + height, z, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, x + width, y + height, z, 1.0f, 1.0f, color)
        vertex(consumer, matrix, normal, x + width, y, z, 1.0f, 0.0f, color)
        vertex(consumer, matrix, normal, x, y, z, 0.0f, 0.0f, color)
        vertex(consumer, matrix, normal, x, y + height, z, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, x, y, z, 0.0f, 0.0f, color)
        vertex(consumer, matrix, normal, x + width, y, z, 1.0f, 0.0f, color)
        vertex(consumer, matrix, normal, x + width, y + height, z, 1.0f, 1.0f, color)
    }

    private fun renderTexturedQuadClipped(
        context: RenderContext,
        texture: ResourceLocation,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Int,
        clip: ClipRect,
        z: Float,
    ) {
        val clippedLeft = max(x, clip.left)
        val clippedTop = max(y, clip.top)
        val clippedRight = min(x + width, clip.right)
        val clippedBottom = min(y + height, clip.bottom)
        if (clippedLeft >= clippedRight || clippedTop >= clippedBottom) {
            return
        }

        val u0 = (clippedLeft - x) / width
        val u1 = (clippedRight - x) / width
        val v0 = (clippedTop - y) / height
        val v1 = (clippedBottom - y) / height
        val consumer = context.buffer.getBuffer(RenderType.entityTranslucentEmissive(texture))
        val matrix = context.poseStack.last().pose()
        val normal = context.poseStack.last().normal()

        vertex(consumer, matrix, normal, clippedLeft, clippedBottom, z, u0, v1, color)
        vertex(consumer, matrix, normal, clippedRight, clippedBottom, z, u1, v1, color)
        vertex(consumer, matrix, normal, clippedRight, clippedTop, z, u1, v0, color)
        vertex(consumer, matrix, normal, clippedLeft, clippedTop, z, u0, v0, color)
        vertex(consumer, matrix, normal, clippedLeft, clippedBottom, z, u0, v1, color)
        vertex(consumer, matrix, normal, clippedLeft, clippedTop, z, u0, v0, color)
        vertex(consumer, matrix, normal, clippedRight, clippedTop, z, u1, v0, color)
        vertex(consumer, matrix, normal, clippedRight, clippedBottom, z, u1, v1, color)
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

    private fun drawCentered(context: RenderContext, text: Component, y: Int, color: Int) {
        val width = context.font.width(text)
        context.poseStack.pushPose()
        context.poseStack.translate(0.0f, 0.0f, LayerLayout.TEXT_Z)
        context.font.drawInBatch(
            text,
            (-width / 2).toFloat(),
            y.toFloat(),
            color,
            false,
            context.poseStack.last().pose(),
            context.buffer,
            Font.DisplayMode.SEE_THROUGH,
            0,
            LightTexture.FULL_BRIGHT,
        )
        context.poseStack.popPose()
    }

    private fun beginOverlayRender() {
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableDepthTest()
        RenderSystem.depthMask(false)
    }

    private fun endOverlayRender() {
        RenderSystem.depthMask(true)
        RenderSystem.enableDepthTest()
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f)
    }

    private fun ClientOpening.anchor(): Vec3 {
        val pos = snapshot.pos
        return Vec3(
            pos.x + WorldLayout.ANCHOR_X,
            pos.y + WorldLayout.ANCHOR_Y,
            pos.z + WorldLayout.ANCHOR_Z,
        )
    }

    private fun easeOutCubic(value: Float): Float {
        return 1.0f - (1.0f - value).pow(3)
    }

    private fun easeOutQuint(value: Float): Float {
        return 1.0f - (1.0f - value).pow(5)
    }

    private fun withAlpha(rgb: Int, alpha: Float): Int {
        val alphaByte = (alpha.coerceIn(0.0f, 1.0f) * 255.0f).toInt()
        return (alphaByte shl 24) or (rgb and 0x00FFFFFF)
    }

    private fun rarityColor(rarity: String): Int {
        return when (rarity) {
            "common" -> ResultLayout.COMMON_COLOR
            "rare" -> ResultLayout.RARE_COLOR
            "legendary" -> ResultLayout.LEGENDARY_COLOR
            else -> PanelLayout.TEXT_COLOR
        }
    }

    private fun registerWhiteTexture(): ResourceLocation {
        val image = NativeImage(1, 1, false)
        image.setPixelRGBA(0, 0, 0xFFFFFFFF.toInt())
        return Minecraft.getInstance().textureManager.register(
            "${SvoShopMod.MODID}_opening_white",
            DynamicTexture(image),
        )
    }

    private data class RenderContext(
        val poseStack: PoseStack,
        val buffer: MultiBufferSource.BufferSource,
        val font: Font,
        val itemRenderer: ItemRenderer,
    )

    private data class ClipRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        fun edgeFadeAlpha(centerX: Float, fadeWidth: Float): Float {
            val leftFade = ((centerX - left) / fadeWidth).coerceIn(0.0f, 1.0f)
            val rightFade = ((right - centerX) / fadeWidth).coerceIn(0.0f, 1.0f)
            return min(leftFade, rightFade)
        }
    }

    private data class ReelState(
        val rawOffset: Double,
        val centerIndex: Int,
        val revealProgress: Float,
        val revealEase: Float,
        val pointerAlpha: Float,
        val winnerIndex: Int,
    ) {
        fun item(logicalIndex: Int): ReelItemState {
            val x = (logicalIndex * ReelLayout.ITEM_SPACING - rawOffset).toFloat()
            val isWinner = revealProgress > 0.0f && logicalIndex == winnerIndex
            val revealAlpha = if (revealProgress > 0.0f && !isWinner) 1.0f - revealEase else 1.0f
            val scale = if (isWinner) 1.0f + ReelLayout.WINNER_SCALE_BONUS * revealEase else 1.0f
            val size = ReelLayout.ICON_SIZE * scale

            return ReelItemState(
                centerX = x,
                left = x - size / 2.0f,
                top = ReelLayout.ICON_Y - (size - ReelLayout.ICON_SIZE) / 2.0f,
                size = size,
                alpha = revealAlpha,
                clipToReel = !isWinner,
            )
        }

        companion object {
            fun from(opening: ClientOpening, now: Long): ReelState {
                val snapshot = opening.snapshot
                val rawOffset = reelOffset(opening, now)
                val revealProgress = revealProgress(opening, now)
                return ReelState(
                    rawOffset = rawOffset,
                    centerIndex = floor(rawOffset / ReelLayout.ITEM_SPACING).toInt(),
                    revealProgress = revealProgress,
                    revealEase = easeOutCubic(revealProgress),
                    pointerAlpha = pointerAlpha(opening, now),
                    winnerIndex = snapshot.winnerIndex,
                )
            }

            private fun reelOffset(opening: ClientOpening, now: Long): Double {
                val snapshot = opening.snapshot
                val itemCount = snapshot.reelItems.size
                if (snapshot.resultAtMillis > 0L && now >= snapshot.resultAtMillis) {
                    val stopDuration = snapshot.stopDurationMillis.coerceAtLeast(1L).toDouble()
                    val progress = ((now - snapshot.resultAtMillis) / stopDuration).coerceIn(0.0, 1.0)
                    val eased = easeOutQuint(progress.toFloat()).toDouble()
                    return snapshot.winnerIndex * ReelLayout.ITEM_SPACING.toDouble() * eased
                }
                return ((now - snapshot.startedAtMillis) / ReelLayout.SPIN_STEP_MILLIS) % (itemCount * ReelLayout.ITEM_SPACING)
            }

            private fun pointerAlpha(opening: ClientOpening, now: Long): Float {
                val revealAt = opening.snapshot.revealAtMillis
                if (revealAt <= 0L || now < revealAt) {
                    return 1.0f
                }
                val progress = ((now - revealAt) / ReelLayout.POINTER_FADE_DURATION_MILLIS).coerceIn(0.0, 1.0)
                return 1.0f - easeOutCubic(progress.toFloat())
            }

            private fun revealProgress(opening: ClientOpening, now: Long): Float {
                val snapshot = opening.snapshot
                val isReveal = snapshot.phase == CasinoOpeningPhase.REVEAL || snapshot.phase == CasinoOpeningPhase.FADING
                if (!isReveal || snapshot.result == null || snapshot.revealAtMillis <= 0L) {
                    return 0.0f
                }
                val duration = max(1L, snapshot.fadeAtMillis - snapshot.revealAtMillis)
                return ((now - snapshot.revealAtMillis).toFloat() / duration).coerceIn(0.0f, 1.0f)
            }
        }
    }

    private data class ReelItemState(
        val centerX: Float,
        val left: Float,
        val top: Float,
        val size: Float,
        val alpha: Float,
        val clipToReel: Boolean,
    )
}
