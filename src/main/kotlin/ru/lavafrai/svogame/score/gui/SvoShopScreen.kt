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
    private var lastStatus = 0
    private var statusMessage: Component? = null
    private var statusTimer = 0

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        renderBackground(pGuiGraphics)
        checkStatus()
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)
        renderTooltip(pGuiGraphics, pMouseX, pMouseY)
        renderStatus(pGuiGraphics)
    }

    private fun checkStatus() {
        val current = menu.getStatus()
        if (current != lastStatus) {
            lastStatus = current
            val code = current and 0xFF
            handleStatusCode(code)
        }

        if (statusTimer > 0) {
            statusTimer--
        } else {
            statusMessage = null
        }
    }

    private fun handleStatusCode(code: Int) {
        statusTimer = 100 // 5 seconds
        val status = ShopTransactionResult.fromId(code) ?: return

        statusMessage = when (status) {
            ShopTransactionResult.SUCCESS -> Component.translatable("gui.score.shop.transaction.success").withStyle(net.minecraft.ChatFormatting.GREEN)
            ShopTransactionResult.NOT_ENOUGH_MONEY -> Component.translatable("gui.score.shop.transaction.not_enough_money").withStyle(net.minecraft.ChatFormatting.RED)
            ShopTransactionResult.NO_SPACE -> Component.translatable("gui.score.shop.transaction.no_space").withStyle(net.minecraft.ChatFormatting.RED)
            ShopTransactionResult.PERMISSION_DENIED -> Component.translatable("gui.score.shop.transaction.permission_denied").withStyle(net.minecraft.ChatFormatting.RED)
        }
    }

    private fun renderStatus(guiGraphics: GuiGraphics) {
        if (statusTimer <= 0) return
        val msg = statusMessage ?: return

        // Animation
        val fadeTime = 20
        val alpha = if (statusTimer > fadeTime) 1.0f else statusTimer.toFloat() / fadeTime.toFloat()
        val floatOffset = (100 - statusTimer) * 0.2f

        val x = (width - font.width(msg)) / 2
        val y = (height - imageHeight) / 2 - 15// - floatOffset

        val color = (255 * alpha).toInt() shl 24 or 0xFFFFFF

        RenderSystem.enableBlend()
        guiGraphics.drawString(font, msg, x, y.toInt(), color)
        RenderSystem.disableBlend()
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)
        val balanceText = Component.translatable("gui.score.shop.balance", menu.getBalance())
        val xPos = imageWidth - font.width(balanceText) - 6
        pGuiGraphics.drawString(font, balanceText, xPos, titleLabelY, 0x404040, false)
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
