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
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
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
import ru.lavafrai.svogame.score.shop.CasinoOpeningReelItem
import ru.lavafrai.svogame.score.shop.CasinoOpeningSnapshot
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import java.util.concurrent.ConcurrentHashMap

@Mod.EventBusSubscriber(modid = SvoShopMod.MODID, value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.FORGE)
object CasinoOpeningWorldRenderer {
    private const val GLOW_TEXTURE_SIZE = 1024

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
        const val COLOR = 0xE6101014.toInt()
        const val BORDER_COLOR = 0xFF3E3E46.toInt()

        const val REEL_BACKGROUND_X = -116.0f
        const val REEL_BACKGROUND_Y = -52.0f
        const val REEL_BACKGROUND_WIDTH = 232.0f
        const val REEL_BACKGROUND_HEIGHT = 36.0f

        const val TITLE_Y = -72
        const val TEXT_COLOR = 0xFFFFFFFF.toInt()
    }

    private object LayerLayout {
        const val DEPTH_OCCLUDER_Z = 0.07f
        const val PANEL_Z = 0.08f
        const val REEL_BACKGROUND_Z = 0.09f
        const val ICON_Z = 0.12f
        const val TEXT_Z = 0.42f
        const val POINTER_Z = 0.44f
    }

    private object ReelLayout {
        const val VISIBLE_ITEMS = 5
        const val BUFFER_ITEMS = 2
        const val ITEM_SPACING = 40
        const val ICON_SIZE = 28.0f
        const val ICON_Y = -48.0f
        const val REVEAL_ICON_SIZE = 78.0f
        const val REVEAL_ICON_Y = -54.0f
        const val CARD_PADDING = 4.0f

        const val SPIN_STEP_MILLIS = 18.0
        const val MIN_DRAW_ALPHA = 0.02f
        const val EDGE_FADE_WIDTH = 34.0f

        const val POINTER_X = 0.0f
        const val POINTER_Y = -10.0f
        const val POINTER_SIZE = 8.0f
        const val POINTER_COLOR = 0xFFFF5555.toInt()
        const val POINTER_FADE_DURATION_MILLIS = 800.0

        const val AMOUNT_TEXT_SCALE = 0.72f
        const val AMOUNT_TEXT_PADDING = 1.5f
        const val AMOUNT_TEXT_COLOR = 0xFFFFFFFF.toInt()

        const val LABEL_Y = 4
        const val LABEL_SCALE = 0.78f
        const val LABEL_MAX_WIDTH = 220
    }

    private object ResultLayout {
        const val NAME_Y = 28
        const val RARITY_Y = 40
        const val LINE_STEP = 12

        const val COMMON_COLOR = 0xFFB8B8B8.toInt()
        const val RARE_COLOR = 0xFF55A7FF.toInt()
        const val LEGENDARY_COLOR = 0xFFFFB43C.toInt()
        const val DUPLICATE_COLOR = 0xFFFFD76A.toInt()
        const val COMPENSATION_COLOR = 0xFFCFCFDA.toInt()
    }

    private val whiteTexture: ResourceLocation by lazy { registerWhiteTexture() }
    private val radialGlowTexture: ResourceLocation by lazy { registerRadialGlowTexture() }
    private val lastSoundStepByOpening = ConcurrentHashMap<String, Int>()
    private val revealSoundKeys = ConcurrentHashMap.newKeySet<String>()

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
        val now = opening.estimatedServerNow(Util.getMillis())
        playOpeningSounds(opening, minecraft, anchor, now)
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
        renderOpening(opening, RenderContext(poseStack, buffer, minecraft.font, minecraft.itemRenderer), now)
        poseStack.popPose()
    }

    private fun renderOpening(opening: ClientOpening, context: RenderContext, now: Long) {
        val snapshot = opening.snapshot

        renderOpeningPanel(context)
        context.buffer.endBatch()
        drawCentered(
            context,
            Component.translatable("gui.svoshop.casino.opening.title", snapshot.openerName),
            PanelLayout.TITLE_Y,
            PanelLayout.TEXT_COLOR,
        )

        renderReel(opening, context, now)
        renderResultText(opening, context)
        context.buffer.endBatch()
        renderPanelDepthOccluder(context)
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
        val panelClip = ClipRect(
            left = PanelLayout.X,
            top = PanelLayout.Y,
            right = PanelLayout.X + PanelLayout.WIDTH,
            bottom = PanelLayout.Y + PanelLayout.HEIGHT,
        )
        val visibleItems = buildList {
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
                if (alpha > ReelLayout.MIN_DRAW_ALPHA) {
                    add(VisibleReelItem(itemIndex, itemState, alpha))
                }
            }
        }

        visibleItems.forEach { visible ->
            val item = items[visible.itemIndex]
            val itemState = visible.state
            renderItemCard(
                context,
                itemState.left,
                itemState.top,
                itemState.size,
                visible.alpha,
                itemState.isWinner,
                item.rarity,
                reelClip.takeIf { itemState.clipToReel },
            )
            if (itemState.isWinner) {
                renderRadialGlow(
                    context,
                    itemState.centerX,
                    itemState.top + itemState.size * 0.55f,
                    itemState.size * 1.30f,
                    accentColor(item.rarity),
                    visible.alpha * state.revealEase * state.revealEase * 0.76f,
                    panelClip,
                )
            }
        }
        context.buffer.endBatch()

        visibleItems.forEach { visible ->
            val item = items[visible.itemIndex]
            val itemState = visible.state
            renderIcon(
                item.icon,
                context,
                itemState.left,
                itemState.top,
                itemState.size,
                iconAlpha(visible.alpha),
                reelClip.takeIf { itemState.clipToReel },
            )
        }
        context.buffer.endBatch()

        visibleItems.forEach { visible ->
            val item = items[visible.itemIndex]
            val amount = item.amount?.takeIf { it > 1 } ?: return@forEach
            val itemState = visible.state
            val amountAlpha = visible.alpha * (1.0f - state.revealEase)
            if (amountAlpha <= ReelLayout.MIN_DRAW_ALPHA) {
                return@forEach
            }
            drawItemAmount(
                context,
                "x$amount",
                itemState.left,
                itemState.top,
                itemState.size,
                amountAlpha,
            )
        }

        renderTriangle(
            context,
            ReelLayout.POINTER_X,
            ReelLayout.POINTER_Y,
            ReelLayout.POINTER_SIZE,
            withAlpha(ReelLayout.POINTER_COLOR, state.pointerAlpha),
        )
        renderPointedItemText(snapshot, items, state, context)
    }

    private fun renderPointedItemText(
        snapshot: CasinoOpeningSnapshot,
        items: List<CasinoOpeningReelItem>,
        state: ReelState,
        context: RenderContext,
    ) {
        val isReveal = snapshot.phase == CasinoOpeningPhase.REVEAL || snapshot.phase == CasinoOpeningPhase.FADING
        val text = snapshot.result
            ?.takeIf { isReveal }
            ?.name
            ?: items[Math.floorMod(state.pointedIndex, items.size)].name
        val scale = lerp(ReelLayout.LABEL_SCALE, 1.08f, state.revealEase)
        val y = lerp(ReelLayout.LABEL_Y.toFloat(), ResultLayout.NAME_Y.toFloat(), state.revealEase).toInt()
        drawCenteredFit(
            context,
            text,
            y,
            ReelLayout.LABEL_MAX_WIDTH,
            PanelLayout.TEXT_COLOR,
            scale = scale,
            shadow = false,
        )
    }

    private fun renderResultText(opening: ClientOpening, context: RenderContext) {
        val snapshot = opening.snapshot
        if (snapshot.phase != CasinoOpeningPhase.REVEAL && snapshot.phase != CasinoOpeningPhase.FADING) {
            return
        }

        val result = snapshot.result ?: return
        val isDuplicate = result.duplicateText != null
        var nextLineY = ResultLayout.RARITY_Y
        if (isDuplicate) {
            result.duplicateText?.let {
                drawCentered(context, it, nextLineY, ResultLayout.DUPLICATE_COLOR)
                nextLineY += ResultLayout.LINE_STEP
            }
            result.compensationText?.let {
                drawCentered(context, it, nextLineY, ResultLayout.COMPENSATION_COLOR)
            }
            return
        }

        result.rarity?.let { rarity ->
            drawCentered(
                context,
                Component.translatable("gui.svoshop.casino.opening.rarity.$rarity"),
                nextLineY,
                accentColor(rarity),
            )
            nextLineY += ResultLayout.LINE_STEP
        }
        result.duplicateText?.let {
            drawCentered(context, it, nextLineY, ResultLayout.DUPLICATE_COLOR)
            nextLineY += ResultLayout.LINE_STEP
        }
        result.compensationText?.let {
            drawCentered(context, it, nextLineY, ResultLayout.COMPENSATION_COLOR)
        }
    }

    private fun renderOpeningPanel(context: RenderContext) {
        renderPanel(context, PanelLayout.X, PanelLayout.Y, PanelLayout.WIDTH, PanelLayout.HEIGHT, PanelLayout.COLOR, LayerLayout.PANEL_Z)
        renderFrame(context, PanelLayout.X, PanelLayout.Y, PanelLayout.WIDTH, PanelLayout.HEIGHT, PanelLayout.BORDER_COLOR, LayerLayout.REEL_BACKGROUND_Z)
    }

    private fun renderPanelDepthOccluder(context: RenderContext) {
        RenderSystem.colorMask(false, false, false, false)
        renderSolidTexturedQuad(
            context,
            whiteTexture,
            PanelLayout.X,
            PanelLayout.Y,
            PanelLayout.WIDTH,
            PanelLayout.HEIGHT,
            0xFFFFFFFF.toInt(),
            LayerLayout.DEPTH_OCCLUDER_Z,
        )
        context.buffer.endBatch()
        RenderSystem.colorMask(true, true, true, true)
    }

    private fun renderItemCard(
        context: RenderContext,
        x: Float,
        y: Float,
        size: Float,
        alpha: Float,
        winner: Boolean,
        rarity: String?,
        clip: ClipRect?,
    ) {
        if (winner) {
            return
        }

        val padding = ReelLayout.CARD_PADDING
        val cardX = x - padding
        val cardY = y - padding
        val cardSize = size + padding * 2.0f
        renderTexturedQuad(context, whiteTexture, cardX, cardY, cardSize, cardSize, withAlpha(0x0032323A, alpha * 0.34f), clip, LayerLayout.REEL_BACKGROUND_Z)
        renderRarityGradient(context, cardX, cardY, cardSize, alpha, accentColor(rarity), clip)
    }

    private fun renderRarityGradient(context: RenderContext, x: Float, y: Float, size: Float, alpha: Float, color: Int, clip: ClipRect?) {
        val gradientHeight = size * 0.25f
        val gradientY = y + size - gradientHeight
        renderGradientQuad(
            context,
            x,
            gradientY,
            size,
            gradientHeight,
            topColor = withAlpha(color, 0.0f),
            bottomColor = withAlpha(color, alpha * 0.62f),
            z = LayerLayout.REEL_BACKGROUND_Z,
            clip = clip,
        )
        renderPanel(context, x, y + size - 2.0f, size, 2.0f, withAlpha(color, alpha * 0.9f), LayerLayout.REEL_BACKGROUND_Z, clip)
    }

    private fun renderRadialGlow(context: RenderContext, centerX: Float, centerY: Float, radius: Float, color: Int, alpha: Float, clip: ClipRect?) {
        if (alpha <= 0.0f) {
            return
        }

        val diameter = radius * 2.0f
        renderTexturedQuad(
            context,
            radialGlowTexture,
            centerX - radius,
            centerY - radius,
            diameter,
            diameter,
            withAlpha(color, alpha.coerceIn(0.0f, 1.0f)),
            clip,
            z = LayerLayout.REEL_BACKGROUND_Z,
        )
    }

    private fun playOpeningSounds(opening: ClientOpening, minecraft: Minecraft, anchor: Vec3, now: Long) {
        val snapshot = opening.snapshot
        val key = opening.soundKey()
        if (snapshot.endsAtMillis in 1..<now) {
            lastSoundStepByOpening.remove(key)
            revealSoundKeys.remove(key)
            return
        }

        val reelSize = snapshot.reelItems.size.coerceAtLeast(1)
        val step = floor(ReelState.reelOffset(snapshot, now) / ReelLayout.ITEM_SPACING).toInt()
        val lastStep = lastSoundStepByOpening.put(key, step)
        if (lastStep != null && lastStep != step && snapshot.phase != CasinoOpeningPhase.FADING) {
            val pitch = 0.85f + (step.mod(reelSize) / reelSize.toFloat()) * 0.25f
            minecraft.level?.playLocalSound(anchor.x, anchor.y, anchor.z, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.BLOCKS, 0.18f, pitch, false)
        }

        if (snapshot.revealAtMillis in 1..now && revealSoundKeys.add(key)) {
            val rarity = snapshot.result?.rarity
            val sound = when (rarity) {
                "legendary" -> SoundEvents.PLAYER_LEVELUP
                "rare" -> SoundEvents.AMETHYST_BLOCK_CHIME
                else -> SoundEvents.EXPERIENCE_ORB_PICKUP
            }
            val volume = if (rarity == "legendary") 0.85f else 0.55f
            val pitch = if (rarity == "legendary") 1.08f else 1.18f
            minecraft.level?.playLocalSound(anchor.x, anchor.y, anchor.z, sound, SoundSource.BLOCKS, volume, pitch, false)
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

        val texture = when (val state = ClientAssetIconCache.getOrSchedule(stack)) {
            AssetIconState.Loading -> ClientAssetIconCache.loadingTexture
            is AssetIconState.Ready -> state.texture
            AssetIconState.Failed -> ClientAssetIconCache.missingTexture
        }
        renderTexturedQuad(context, texture, x, y, size, size, withAlpha(0x00FFFFFF, alpha), clip, LayerLayout.ICON_Z)
        return true
    }

    private fun renderPanel(context: RenderContext, x: Float, y: Float, width: Float, height: Float, color: Int, z: Float, clip: ClipRect? = null) {
        renderTexturedQuad(context, whiteTexture, x, y, width, height, color, clip = clip, z = z)
    }

    private fun renderFrame(
        context: RenderContext,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Int,
        z: Float,
        clip: ClipRect? = null,
    ) {
        renderPanel(context, x, y, width, 1.0f, color, z, clip)
        renderPanel(context, x, y + height - 1.0f, width, 1.0f, color, z, clip)
        renderPanel(context, x, y + 1.0f, 1.0f, height - 2.0f, color, z, clip)
        renderPanel(context, x + width - 1.0f, y + 1.0f, 1.0f, height - 2.0f, color, z, clip)
    }

    private fun renderTriangle(context: RenderContext, centerX: Float, y: Float, size: Float, color: Int) {
        val consumer = context.buffer.getBuffer(RenderType.entityTranslucentEmissive(whiteTexture))
        val matrix = context.poseStack.last().pose()
        val normal = context.poseStack.last().normal()
        vertex(consumer, matrix, normal, centerX, y, LayerLayout.POINTER_Z, 0.5f, 0.0f, color)
        vertex(consumer, matrix, normal, centerX + size, y + size, LayerLayout.POINTER_Z, 1.0f, 1.0f, color)
        vertex(consumer, matrix, normal, centerX - size, y + size, LayerLayout.POINTER_Z, 0.0f, 1.0f, color)
        vertex(consumer, matrix, normal, centerX - size, y + size, LayerLayout.POINTER_Z, 0.0f, 1.0f, color)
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

    private fun renderSolidTexturedQuad(
        context: RenderContext,
        texture: ResourceLocation,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        color: Int,
        z: Float,
    ) {
        val consumer = context.buffer.getBuffer(RenderType.entitySolid(texture))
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

    private fun renderGradientQuad(
        context: RenderContext,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        topColor: Int,
        bottomColor: Int,
        z: Float,
        clip: ClipRect? = null,
    ) {
        val clippedLeft = max(x, clip?.left ?: x)
        val clippedTop = max(y, clip?.top ?: y)
        val clippedRight = min(x + width, clip?.right ?: (x + width))
        val clippedBottom = min(y + height, clip?.bottom ?: (y + height))
        if (clippedLeft >= clippedRight || clippedTop >= clippedBottom) {
            return
        }

        val topProgress = ((clippedTop - y) / height).coerceIn(0.0f, 1.0f)
        val bottomProgress = ((clippedBottom - y) / height).coerceIn(0.0f, 1.0f)
        val clippedTopColor = mixColor(topColor, bottomColor, topProgress)
        val clippedBottomColor = mixColor(topColor, bottomColor, bottomProgress)
        val consumer = context.buffer.getBuffer(RenderType.entityTranslucentEmissive(whiteTexture))
        val matrix = context.poseStack.last().pose()
        val normal = context.poseStack.last().normal()

        vertex(consumer, matrix, normal, clippedLeft, clippedBottom, z, 0.0f, 1.0f, clippedBottomColor)
        vertex(consumer, matrix, normal, clippedRight, clippedBottom, z, 1.0f, 1.0f, clippedBottomColor)
        vertex(consumer, matrix, normal, clippedRight, clippedTop, z, 1.0f, 0.0f, clippedTopColor)
        vertex(consumer, matrix, normal, clippedLeft, clippedTop, z, 0.0f, 0.0f, clippedTopColor)
        vertex(consumer, matrix, normal, clippedLeft, clippedBottom, z, 0.0f, 1.0f, clippedBottomColor)
        vertex(consumer, matrix, normal, clippedLeft, clippedTop, z, 0.0f, 0.0f, clippedTopColor)
        vertex(consumer, matrix, normal, clippedRight, clippedTop, z, 1.0f, 0.0f, clippedTopColor)
        vertex(consumer, matrix, normal, clippedRight, clippedBottom, z, 1.0f, 1.0f, clippedBottomColor)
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

    private fun drawCentered(context: RenderContext, text: Component, y: Int, color: Int, scale: Float = 1.0f, shadow: Boolean = false) {
        val width = context.font.width(text)
        context.poseStack.pushPose()
        context.poseStack.translate(0.0f, 0.0f, LayerLayout.TEXT_Z)
        context.poseStack.scale(scale, scale, 1.0f)
        context.font.drawInBatch(
            text,
            (-width / 2).toFloat(),
            y.toFloat() / scale,
            color,
            shadow,
            context.poseStack.last().pose(),
            context.buffer,
            Font.DisplayMode.NORMAL,
            0,
            LightTexture.FULL_BRIGHT,
        )
        context.poseStack.popPose()
    }

    private fun drawCenteredFit(
        context: RenderContext,
        text: Component,
        y: Int,
        maxWidth: Int,
        color: Int,
        scale: Float = 1.0f,
        shadow: Boolean = false,
    ) {
        val width = context.font.width(text)
        if (width <= 0) {
            return
        }
        val effectiveScale = if (width * scale <= maxWidth) {
            scale
        } else {
            (maxWidth / width.toFloat()).coerceAtMost(scale)
        }
        drawCentered(context, text, y, color, effectiveScale, shadow)
    }

    private fun drawItemAmount(
        context: RenderContext,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        alpha: Float,
    ) {
        val scale = ReelLayout.AMOUNT_TEXT_SCALE
        val width = context.font.width(text) * scale
        val textX = x + size - width - ReelLayout.AMOUNT_TEXT_PADDING
        val textY = y + size - context.font.lineHeight * scale + ReelLayout.AMOUNT_TEXT_PADDING

        context.poseStack.pushPose()
        context.poseStack.translate(textX, textY, LayerLayout.TEXT_Z)
        context.poseStack.scale(scale, scale, 1.0f)
        context.font.drawInBatch(
            text,
            0.0f,
            0.0f,
            withAlpha(ReelLayout.AMOUNT_TEXT_COLOR, alpha),
            false,
            context.poseStack.last().pose(),
            context.buffer,
            Font.DisplayMode.NORMAL,
            0,
            LightTexture.FULL_BRIGHT,
        )
        context.poseStack.popPose()
    }

    private fun beginOverlayRender() {
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.enableDepthTest()
        RenderSystem.depthMask(true)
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

    private fun ClientOpening.soundKey(): String {
        return "${snapshot.dimension}:${snapshot.pos.asLong()}:${snapshot.version}"
    }

    private fun easeOutCubic(value: Float): Float {
        return 1.0f - (1.0f - value).pow(3)
    }

    private fun easeOutQuint(value: Float): Float {
        return 1.0f - (1.0f - value).pow(5)
    }

    private fun lerp(start: Float, end: Float, progress: Float): Float {
        return start + (end - start) * progress.coerceIn(0.0f, 1.0f)
    }

    private fun iconAlpha(alpha: Float): Float {
        return kotlin.math.sqrt(alpha.coerceIn(0.0f, 1.0f))
    }

    private fun withAlpha(rgb: Int, alpha: Float): Int {
        val alphaByte = (alpha.coerceIn(0.0f, 1.0f) * 255.0f).toInt()
        return (alphaByte shl 24) or (rgb and 0x00FFFFFF)
    }

    private fun mixColor(start: Int, end: Int, progress: Float): Int {
        val t = progress.coerceIn(0.0f, 1.0f)
        val a = (((start ushr 24) and 255) + (((end ushr 24) and 255) - ((start ushr 24) and 255)) * t).toInt()
        val r = (((start ushr 16) and 255) + (((end ushr 16) and 255) - ((start ushr 16) and 255)) * t).toInt()
        val g = (((start ushr 8) and 255) + (((end ushr 8) and 255) - ((start ushr 8) and 255)) * t).toInt()
        val b = ((start and 255) + ((end and 255) - (start and 255)) * t).toInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun accentColor(rarity: String?): Int {
        return when (rarity) {
            "common" -> ResultLayout.COMMON_COLOR
            "rare" -> ResultLayout.RARE_COLOR
            "legendary" -> ResultLayout.LEGENDARY_COLOR
            else -> 0xFFFFFFFF.toInt()
        }
    }

    private fun revealProgress(snapshot: CasinoOpeningSnapshot, now: Long): Float {
        val isReveal = snapshot.phase == CasinoOpeningPhase.REVEAL || snapshot.phase == CasinoOpeningPhase.FADING
        if (!isReveal || snapshot.result == null || snapshot.revealAtMillis <= 0L) {
            return 0.0f
        }
        val duration = max(1L, snapshot.fadeAtMillis - snapshot.revealAtMillis)
        return ((now - snapshot.revealAtMillis).toFloat() / duration).coerceIn(0.0f, 1.0f)
    }

    private fun registerWhiteTexture(): ResourceLocation {
        val image = NativeImage(1, 1, false)
        image.setPixelRGBA(0, 0, 0xFFFFFFFF.toInt())
        return Minecraft.getInstance().textureManager.register(
            "${SvoShopMod.MODID}_opening_white",
            DynamicTexture(image),
        )
    }

    private fun registerRadialGlowTexture(): ResourceLocation {
        val size = GLOW_TEXTURE_SIZE
        val image = NativeImage(size, size, false)
        val center = (size - 1) / 2.0f

        for (y in 0 until size) {
            for (x in 0 until size) {
                val dx = (x - center) / center
                val dy = (y - center) / center
                val distance = sqrt(dx * dx + dy * dy)
                val falloff = (1.0f - distance).coerceIn(0.0f, 1.0f).pow(2.5f)
                val colorValue = (falloff * 255.0f).toInt().coerceIn(0, 255)

                image.setPixelRGBA(
                    x,
                    y,
                    toNativeABGR(
                        a = colorValue,
                        r = colorValue,
                        g = colorValue,
                        b = colorValue,
                    )
                )
            }
        }

        return Minecraft.getInstance().textureManager.register(
            "${SvoShopMod.MODID}_opening_radial_glow",
            DynamicTexture(image),
        )
    }

    private fun toNativeABGR(a: Int, r: Int, g: Int, b: Int): Int {
        return ((a and 0xFF) shl 24) or
                ((b and 0xFF) shl 16) or
                ((g and 0xFF) shl 8) or
                (r and 0xFF)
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
        val pointedIndex: Int,
    ) {
        fun item(logicalIndex: Int): ReelItemState {
            val x = (logicalIndex * ReelLayout.ITEM_SPACING - rawOffset).toFloat()
            val isWinner = revealProgress > 0.0f && logicalIndex == winnerIndex
            val revealAlpha = if (revealProgress > 0.0f && !isWinner) 1.0f - revealEase else 1.0f
            val size = if (isWinner) {
                lerp(ReelLayout.ICON_SIZE, ReelLayout.REVEAL_ICON_SIZE, revealEase)
            } else {
                ReelLayout.ICON_SIZE
            }
            val top = if (isWinner) {
                lerp(ReelLayout.ICON_Y, ReelLayout.REVEAL_ICON_Y, revealEase)
            } else {
                ReelLayout.ICON_Y
            }

            return ReelItemState(
                centerX = x,
                left = x - size / 2.0f,
                top = top,
                size = size,
                alpha = revealAlpha,
                clipToReel = !isWinner,
                isWinner = isWinner,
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
                    pointedIndex = floor((rawOffset + ReelLayout.ITEM_SPACING / 2.0) / ReelLayout.ITEM_SPACING).toInt(),
                )
            }

            private fun reelOffset(opening: ClientOpening, now: Long): Double {
                return reelOffset(opening.snapshot, now)
            }

            fun reelOffset(snapshot: CasinoOpeningSnapshot, now: Long): Double {
                val itemCount = snapshot.reelItems.size
                if (snapshot.resultAtMillis in 1..now) {
                    val stopDuration = snapshot.stopDurationMillis.coerceAtLeast(1L).toDouble()
                    val progress = ((now - snapshot.resultAtMillis) / stopDuration).coerceIn(0.0, 1.0)
                    val eased = easeOutQuint(progress.toFloat()).toDouble()
                    return snapshot.winnerIndex * ReelLayout.ITEM_SPACING.toDouble() * eased
                }
                return ((now - snapshot.startedAtMillis) / ReelLayout.SPIN_STEP_MILLIS) % (itemCount * ReelLayout.ITEM_SPACING)
            }

            private fun pointerAlpha(opening: ClientOpening, now: Long): Float {
                val revealAt = opening.snapshot.revealAtMillis
                if (revealAt !in 1..now) {
                    return 1.0f
                }
                val progress = ((now - revealAt) / ReelLayout.POINTER_FADE_DURATION_MILLIS).coerceIn(0.0, 1.0)
                return 1.0f - easeOutCubic(progress.toFloat())
            }

            private fun revealProgress(opening: ClientOpening, now: Long): Float {
                return CasinoOpeningWorldRenderer.revealProgress(opening.snapshot, now)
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
        val isWinner: Boolean,
    )

    private data class VisibleReelItem(
        val itemIndex: Int,
        val state: ReelItemState,
        val alpha: Float,
    )
}
