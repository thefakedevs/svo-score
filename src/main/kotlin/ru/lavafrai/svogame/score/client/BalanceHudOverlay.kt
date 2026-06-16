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
    private const val HOTBAR_WIDTH = 182
    private const val HOTBAR_HEIGHT = 22
    private const val HOTBAR_SLOT_TEXTURE_WIDTH = 20
    private const val HOTBAR_SLOT_TEXTURE_HEIGHT = 22
    private const val HOTBAR_GAP = 4
    private const val PANEL_MIN_WIDTH = 48
    private const val PANEL_HEIGHT = 20
    private const val PANEL_PADDING_X = 12
    private const val SCREEN_RIGHT_MARGIN = 8
    private const val TEXT_COLOR = 0xFFE0E0E0.toInt()

    @SubscribeEvent
    fun onRenderHotbar(event: RenderGuiOverlayEvent.Post) {
        if (event.overlay.id() != VanillaGuiOverlay.HOTBAR.id()) {
            return
        }

        val minecraft = Minecraft.getInstance()
        if (minecraft.options.hideGui || minecraft.player == null) {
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
        val hotbarRight = screenWidth / 2 + HOTBAR_WIDTH / 2
        val textWidth = font.width(text)
        val panelWidth = maxOf(textWidth + PANEL_PADDING_X * 2, PANEL_MIN_WIDTH)
        var x = hotbarRight + HOTBAR_GAP
        if (x + panelWidth > screenWidth - SCREEN_RIGHT_MARGIN) {
            x = screenWidth - panelWidth - SCREEN_RIGHT_MARGIN
        }
        val y = screenHeight - HOTBAR_HEIGHT + (HOTBAR_HEIGHT - PANEL_HEIGHT) / 2

        drawHotbarPanel(guiGraphics, x, y, panelWidth, PANEL_HEIGHT)
        guiGraphics.drawString(
            font,
            text,
            x + panelWidth / 2 - textWidth / 2,
            y + (PANEL_HEIGHT - font.lineHeight) / 2,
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
            0,
            0,
        )
        RenderSystem.disableBlend()
    }
}
