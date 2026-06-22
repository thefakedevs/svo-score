package ru.lavafrai.svogame.score.client

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.RenderGuiOverlayEvent
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import ru.lavafrai.svogame.score.misc.SvoShopFormatter

@Mod.EventBusSubscriber(modid = SvoShopMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = [Dist.CLIENT])
object BalanceHudOverlay {
    private val WIDGETS_LOCATION = ResourceLocation("textures/gui/widgets.png")
    private const val HOTBAR_SLOT_TEXTURE_WIDTH = 22
    private const val HOTBAR_SLOT_TEXTURE_HEIGHT = 22
    private const val HOTBAR_WIDTH = 182
    private const val HOTBAR_HEIGHT = 22

    private const val PANEL_HEIGHT = 22
    private const val PANEL_MIN_WIDTH = 44
    private const val PANEL_PADDING_X = 7

    private const val HOTBAR_GAP = 4
    private const val SCREEN_LEFT_MARGIN = 4
    private const val SCREEN_RIGHT_MARGIN = 4
    private const val TEXT_COLOR = 0xFFE0E0E0.toInt()

    @SubscribeEvent
    fun onRenderHotbar(event: RenderGuiOverlayEvent.Post) {
        if (event.overlay.id() != VanillaGuiOverlay.HOTBAR.id()) {
            return
        }

        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        if (minecraft.options.hideGui || player.isSpectator) {
            return
        }

        if (!SvoShopClientState.balanceHudVisible) {
            return
        }

        val balance = SvoShopClientState.latestBalance ?: return
        render(event.guiGraphics, minecraft, balance)
    }

    private fun render(guiGraphics: GuiGraphics, minecraft: Minecraft, balance: Int) {
        val font = minecraft.font
        val text = SvoShopFormatter.formatPrice(balance.toLong())

        val screenWidth = guiGraphics.guiWidth()
        val screenHeight = guiGraphics.guiHeight()

        val textWidth = font.width(text)
        val panelWidth = maxOf(textWidth + PANEL_PADDING_X * 2, PANEL_MIN_WIDTH)

        val hotbarRight = screenWidth / 2 + HOTBAR_WIDTH / 2
        val preferredX = hotbarRight + HOTBAR_GAP

        val minX = SCREEN_LEFT_MARGIN
        val maxX = screenWidth - SCREEN_RIGHT_MARGIN - panelWidth

        val x = preferredX.coerceIn(minX, maxX)

        val hotbarTop = screenHeight - HOTBAR_HEIGHT
        val y = hotbarTop// + (HOTBAR_HEIGHT - PANEL_HEIGHT) / 2

        drawHotbarPanel(guiGraphics, x, y, panelWidth, PANEL_HEIGHT)

        val textX = x + (panelWidth - textWidth) / 2
        val textY = y + (PANEL_HEIGHT - font.lineHeight) / 2

        guiGraphics.drawString(
            font,
            text,
            textX,
            textY,
            TEXT_COLOR,
            false,
        )
    }

    private fun drawHotbarPanel(guiGraphics: GuiGraphics, x: Int, y: Int, width: Int, height: Int) {
        RenderSystem.enableBlend()
        guiGraphics.blitNineSliced(
            WIDGETS_LOCATION,
            x,
            y,
            width,
            height,
            4,
            4,
            HOTBAR_SLOT_TEXTURE_WIDTH,
            HOTBAR_SLOT_TEXTURE_HEIGHT,
            60,
            23,
        )
        RenderSystem.disableBlend()
    }
}
