package ru.lavafrai.svogame.score.gui

import com.mojang.logging.LogUtils
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Inventory
import ru.lavafrai.svogame.score.misc.SvoShopFormatter
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopActionPacket
import kotlin.math.max

class SvoShopScreen(
    menu: SvoShopMenu,
    playerInventory: Inventory,
    title: Component,
) : AbstractContainerScreen<SvoShopMenu>(menu, playerInventory, title) {
    private companion object {
        private val logger = LogUtils.getLogger()
        const val TAB_WIDTH = 27
        const val TAB_HEIGHT = 28
        const val TAB_CLICK_HEIGHT = 32
        const val TAB_OFFSET_Y = 29
        const val TAB_ICON_X = 5
        const val TAB_ICON_Y = 8
        const val TAB_TEX_WIDTH = 26
        const val TAB_TEX_HEIGHT = 31
        const val PAGINATION_LABEL_Y = 73
        const val PAGINATION_MARGIN = 6
        const val PAGINATION_BUTTON_WIDTH = 8
        const val PAGINATION_SPACING = 6
        const val COLOR_DEFAULT = 0x404040
        const val COLOR_HOVERED = 0xFF45A5FF.toInt()
    }

    private val texture = ResourceLocation("minecraft", "textures/gui/container/generic_54.png")
    private val creativeTabsTexture = ResourceLocation("textures/gui/container/creative_inventory/tabs.png")
    private var statusMessage: Component? = null
    private var statusTimer = 0

    override fun render(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        renderBackground(guiGraphics)
        super.render(guiGraphics, mouseX, mouseY, partialTick)
        renderShopEntries(guiGraphics)
        renderEntryCounts(guiGraphics)
        renderTabTooltips(guiGraphics, mouseX, mouseY)
        renderTooltip(guiGraphics, mouseX, mouseY)
        renderStatus(guiGraphics)
        renderLoadingState(guiGraphics)
    }

    override fun renderLabels(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        guiGraphics.drawString(font, title, titleLabelX, titleLabelY, COLOR_DEFAULT, false)
        guiGraphics.drawString(font, playerInventoryTitle, 8, PAGINATION_LABEL_Y, COLOR_DEFAULT, false)

        val snapshot = menu.currentSnapshot()
        val balanceText = Component.translatable(
            "gui.svoshop.shop.balance",
            SvoShopFormatter.formatBalanceAccurate(snapshot.balance.toLong())
        )
        guiGraphics.drawString(font, balanceText, imageWidth - font.width(balanceText) - 6, titleLabelY, COLOR_DEFAULT, false)
        renderPagination(guiGraphics, mouseX, mouseY)
    }

    override fun renderBg(guiGraphics: GuiGraphics, partialTick: Float, mouseX: Int, mouseY: Int) {
        RenderSystem.enableBlend()
        renderTabs(guiGraphics, false)

        RenderSystem.setShader(GameRenderer::getPositionTexShader)
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f)
        RenderSystem.setShaderTexture(0, texture)

        val x = (width - imageWidth) / 2
        val y = (height - imageHeight) / 2
        guiGraphics.blit(texture, x, y, 0, 0, imageWidth, 3 * 18 + 17)
        guiGraphics.blit(texture, x, y + 3 * 18 + 17, 0, 126, imageWidth, 96)

        renderTabs(guiGraphics, true)
        RenderSystem.disableBlend()
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (handleTabClick(mouseX, mouseY)) {
            return true
        }
        if (handlePaginationClick(mouseX, mouseY)) {
            return true
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    fun handleTransactionResult(result: ShopTransactionResult) {
        statusTimer = 100
        statusMessage = when (result) {
            ShopTransactionResult.Success ->
                Component.translatable("gui.svoshop.shop.transaction.success").withStyle(ChatFormatting.GREEN)
            ShopTransactionResult.NotEnoughMoney ->
                Component.translatable("gui.svoshop.shop.transaction.not_enough_money").withStyle(ChatFormatting.RED)
            ShopTransactionResult.NoSpace ->
                Component.translatable("gui.svoshop.shop.transaction.no_space").withStyle(ChatFormatting.RED)
            ShopTransactionResult.PermissionDenied ->
                Component.translatable("gui.svoshop.shop.transaction.permission_denied").withStyle(ChatFormatting.RED)
            ShopTransactionResult.WorldNotLoaded ->
                Component.translatable("gui.svoshop.shop.transaction.world_not_loaded").withStyle(ChatFormatting.RED)
            ShopTransactionResult.EntitySpawnFailed ->
                Component.translatable("gui.svoshop.shop.transaction.entity_spawn_failed").withStyle(ChatFormatting.RED)
            ShopTransactionResult.KitUnavailable ->
                Component.translatable("gui.svoshop.shop.transaction.kit_unavailable").withStyle(ChatFormatting.RED)
            is ShopTransactionResult.KitStoredForLater ->
                Component.translatable("gui.svoshop.shop.transaction.kit_overflow", result.leftoverItems).withStyle(ChatFormatting.YELLOW)
            is ShopTransactionResult.GenericFailure ->
                Component.literal(result.message).withStyle(ChatFormatting.RED)
            is ShopTransactionResult.EntitySpawned ->
                Component.translatable(
                    "gui.svoshop.shop.transaction.entity_spawned",
                    result.entityName,
                    result.platformName,
                ).withStyle(ChatFormatting.GREEN)
            is ShopTransactionResult.SpawnPlatformOccupied ->
                Component.translatable(
                    "gui.svoshop.shop.transaction.spawn_platform_occupied",
                    result.categories.joinToString(", "),
                ).withStyle(ChatFormatting.RED)
            is ShopTransactionResult.NoSpawnPlatforms ->
                Component.translatable(
                    "gui.svoshop.shop.transaction.no_spawn_platforms",
                    result.categories.joinToString(", "),
                ).withStyle(ChatFormatting.RED)
        }
    }

    private fun renderTabTooltips(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val tabs = menu.currentSnapshot().tabs
        val tabY = topPos - TAB_OFFSET_Y

        tabs.forEachIndexed { index, tab ->
            val tabX = leftPos + index * TAB_WIDTH
            if (mouseX in tabX..(tabX + TAB_WIDTH) && mouseY in tabY..(tabY + TAB_HEIGHT)) {
                guiGraphics.renderTooltip(font, tab.name, mouseX, mouseY)
            }
        }
    }

    private fun renderTabs(guiGraphics: GuiGraphics, selected: Boolean) {
        val snapshot = menu.currentSnapshot()
        val tabY = topPos - TAB_OFFSET_Y + 1

        snapshot.tabs.forEachIndexed { index, tab ->
            val isSelected = index == snapshot.selectedTab
            if (isSelected != selected) {
                return@forEachIndexed
            }

            val tabX = leftPos + index * TAB_WIDTH
            guiGraphics.blit(creativeTabsTexture, tabX, tabY, 0, if (isSelected) 32 else 0, TAB_TEX_WIDTH, TAB_TEX_HEIGHT)
            guiGraphics.renderItem(tab.icon, tabX + TAB_ICON_X, tabY + TAB_ICON_Y)
        }
    }

    private fun renderPagination(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val snapshot = menu.currentSnapshot()
        val tab = snapshot.tabs.getOrNull(snapshot.selectedTab) ?: return
        val totalPages = max(1, (tab.totalEntries + 26) / 27)
        val label = Component.literal("${snapshot.selectedPage + 1} / $totalPages")
        val labelWidth = font.width(label)

        val nextX = imageWidth - PAGINATION_MARGIN - PAGINATION_BUTTON_WIDTH
        val labelX = nextX - PAGINATION_SPACING - labelWidth
        val prevX = labelX - PAGINATION_SPACING - PAGINATION_BUTTON_WIDTH
        val buttonY = PAGINATION_LABEL_Y - 1

        guiGraphics.drawString(font, label, labelX, PAGINATION_LABEL_Y, COLOR_DEFAULT, false)

        val localMouseX = mouseX - leftPos
        val localMouseY = mouseY - topPos
        if (snapshot.selectedPage > 0) {
            val hovered = localMouseX in prevX..(prevX + PAGINATION_BUTTON_WIDTH) &&
                localMouseY in buttonY..(buttonY + PAGINATION_BUTTON_WIDTH)
            guiGraphics.drawString(font, "<", prevX, buttonY, if (hovered) COLOR_HOVERED else COLOR_DEFAULT, false)
        }
        if (snapshot.selectedPage < totalPages - 1) {
            val hovered = localMouseX in nextX..(nextX + PAGINATION_BUTTON_WIDTH) &&
                localMouseY in buttonY..(buttonY + PAGINATION_BUTTON_WIDTH)
            guiGraphics.drawString(font, ">", nextX, buttonY, if (hovered) COLOR_HOVERED else COLOR_DEFAULT, false)
        }
    }

    private fun handleTabClick(mouseX: Double, mouseY: Double): Boolean {
        val snapshot = menu.currentSnapshot()
        val tabY = topPos - TAB_OFFSET_Y

        snapshot.tabs.forEachIndexed { index, _ ->
            val tabX = leftPos + index * TAB_WIDTH
            if (mouseX >= tabX && mouseX <= tabX + TAB_WIDTH && mouseY >= tabY && mouseY <= tabY + TAB_CLICK_HEIGHT) {
                if (snapshot.selectedTab != index) {
                    SvoShopNetwork.CHANNEL.sendToServer(SvoShopActionPacket(index, 0))
                }
                return true
            }
        }

        return false
    }

    private fun handlePaginationClick(mouseX: Double, mouseY: Double): Boolean {
        val snapshot = menu.currentSnapshot()
        val tab = snapshot.tabs.getOrNull(snapshot.selectedTab) ?: return false
        val totalPages = max(1, (tab.totalEntries + 26) / 27)
        if (totalPages <= 1) {
            return false
        }

        val label = Component.literal("${snapshot.selectedPage + 1} / $totalPages")
        val labelWidth = font.width(label)
        val nextX = leftPos + imageWidth - PAGINATION_MARGIN - PAGINATION_BUTTON_WIDTH
        val labelX = nextX - PAGINATION_SPACING - labelWidth
        val prevX = labelX - PAGINATION_SPACING - PAGINATION_BUTTON_WIDTH
        val buttonY = topPos + PAGINATION_LABEL_Y - 1

        if (snapshot.selectedPage > 0 &&
            mouseX >= prevX && mouseX <= prevX + PAGINATION_BUTTON_WIDTH &&
            mouseY >= buttonY && mouseY <= buttonY + PAGINATION_BUTTON_WIDTH
        ) {
            SvoShopNetwork.CHANNEL.sendToServer(SvoShopActionPacket(snapshot.selectedTab, snapshot.selectedPage - 1))
            return true
        }

        if (snapshot.selectedPage < totalPages - 1 &&
            mouseX >= nextX && mouseX <= nextX + PAGINATION_BUTTON_WIDTH &&
            mouseY >= buttonY && mouseY <= buttonY + PAGINATION_BUTTON_WIDTH
        ) {
            SvoShopNetwork.CHANNEL.sendToServer(SvoShopActionPacket(snapshot.selectedTab, snapshot.selectedPage + 1))
            return true
        }

        return false
    }

    private fun renderStatus(guiGraphics: GuiGraphics) {
        val message = statusMessage ?: return
        if (statusTimer <= 0) {
            return
        }

        val fadeTime = 20
        val alpha = if (statusTimer > fadeTime) 1.0f else statusTimer.toFloat() / fadeTime.toFloat()
        val color = (255 * alpha).toInt() shl 24 or 0xFFFFFF
        guiGraphics.drawString(font, message, (width - font.width(message)) / 2, topPos - 42, color)
        statusTimer--
    }

    private fun renderLoadingState(guiGraphics: GuiGraphics) {
        if (!menu.currentSnapshot().loading) {
            return
        }

        val loadingText = Component.translatable("gui.svoshop.shop.loading")
        guiGraphics.drawString(font, loadingText, (width - font.width(loadingText)) / 2, topPos + 37, 0x808080, false)
    }

    private fun renderEntryCounts(guiGraphics: GuiGraphics) {
        val snapshot = menu.currentSnapshot()
        snapshot.pageEntries.forEachIndexed { index, entry ->
            val countText = entry.countText ?: return@forEachIndexed
            val x = leftPos + 8 + (index % 9) * 18
            val y = topPos + 18 + (index / 9) * 18
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(0.0f, 0.0f, 120.0f)
            guiGraphics.renderItemDecorations(font, entry.icon, x, y, countText)
            guiGraphics.pose().popPose()
        }
    }

    private fun renderShopEntries(guiGraphics: GuiGraphics) {
        val snapshot = menu.currentSnapshot()
        snapshot.pageEntries.forEachIndexed { index, entry ->
            val slot = menu.slots.getOrNull(36 + index) ?: return@forEachIndexed
            if (!slot.item.isEmpty) {
                return@forEachIndexed
            }

            if (entry.icon.isEmpty) {
                return@forEachIndexed
            }

            val x = leftPos + 8 + (index % 9) * 18
            val y = topPos + 18 + (index / 9) * 18
            logger.info(
                "Fallback-rendering shop entry {}: item={} count={} badge={} emptySlot=true",
                index,
                entry.icon.item,
                entry.icon.count,
                entry.countText ?: "-"
            )
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(0.0f, 0.0f, 20.0f)
            guiGraphics.renderItem(entry.icon, x, y)
            guiGraphics.pose().popPose()
        }
    }
}
