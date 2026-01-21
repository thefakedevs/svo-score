package ru.lavafrai.svogame.score.gui

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Inventory

class SvoShopScreen(
    pMenu: SvoShopMenu,
    pPlayerInventory: Inventory,
    pTitle: Component
) : AbstractContainerScreen<SvoShopMenu>(pMenu, pPlayerInventory, pTitle) {

    private val TEXTURE = ResourceLocation("minecraft", "textures/gui/container/generic_54.png")

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        renderBackground(pGuiGraphics)
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)
        renderTooltip(pGuiGraphics, pMouseX, pMouseY)
    }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader)
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f)
        RenderSystem.setShaderTexture(0, TEXTURE)
        val x = (width - imageWidth) / 2
        val y = (height - imageHeight) / 2

        // Draw top part (container slots) - 3 rows
        pGuiGraphics.blit(TEXTURE, x, y, 0, 0, imageWidth, 3 * 18 + 17)
        // Draw bottom part (player inventory)
        pGuiGraphics.blit(TEXTURE, x, y + 3 * 18 + 17, 0, 126, imageWidth, 96)
    }
}

