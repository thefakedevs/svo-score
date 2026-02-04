package ru.lavafrai.svogame.score.gui

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Inventory
import ru.lavafrai.svogame.score.misc.ScoreFormatter
import ru.lavafrai.svogame.score.network.ScoreNetwork
import ru.lavafrai.svogame.score.network.packets.ShopActionPacket

class SvoShopScreen(
    pMenu: SvoShopMenu,
    pPlayerInventory: Inventory,
    pTitle: Component
) : AbstractContainerScreen<SvoShopMenu>(pMenu, pPlayerInventory, pTitle) {

    private companion object {
        const val TAB_WIDTH = 27
        const val TAB_HEIGHT = 28
        const val TAB_CLICK_HEIGHT = 32
        const val TAB_OFFSET_X = 0
        const val TAB_OFFSET_Y = 29
        const val TAB_ICON_X = 5
        const val TAB_ICON_Y = 8
        const val TAB_TEX_WIDTH = 26
        const val TAB_TEX_HEIGHT = 31

        const val GAP_Y = 73
        const val PAGINATION_MARGIN = 6
        const val PAGINATION_BTN_WIDTH = 8
        const val PAGINATION_SPACING = 6
        const val COLOR_HOVERED = 0xFF45A5FF
        const val COLOR_DEFAULT = 0x404040
    }

    private val TEXTURE = ResourceLocation("minecraft", "textures/gui/container/generic_54.png")
    private val CREATIVE_TABS_LOCATION = ResourceLocation("textures/gui/container/creative_inventory/tabs.png")
    private var statusMessage: Component? = null
    private var statusTimer = 0
    private var clientBalance = 0
    private var clientTab = 0
    private var clientPage = 0

    override fun init() {
        super.init()
        // No widgets needed if handling manual clicks
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        renderBackground(pGuiGraphics)
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)
        renderTabsTooltips(pGuiGraphics, pMouseX, pMouseY)
        renderTooltip(pGuiGraphics, pMouseX, pMouseY)
        renderStatus(pGuiGraphics)
    }

    private fun renderTabsTooltips(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)
        val x = (width - imageWidth) / 2
        val y = (height - imageHeight) / 2

        val startX = x + TAB_OFFSET_X

        for ((index, tab) in tabs.withIndex()) {
            val tabX = startX + index * TAB_WIDTH
            val tabY = y - TAB_OFFSET_Y

            if (mouseX in tabX..(tabX + TAB_WIDTH) && mouseY in tabY..(tabY + TAB_HEIGHT)) {
                 guiGraphics.renderTooltip(font, tab.name, mouseX, mouseY)
            }
        }
    }
    private fun renderTabs(guiGraphics: GuiGraphics, selected: Boolean) {
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)
        val x = (width - imageWidth) / 2
        val y = (height - imageHeight) / 2 + 1

        val startX = x + TAB_OFFSET_X

        for ((index, tab) in tabs.withIndex()) {
            val isSelected = index == clientTab
            if (isSelected != selected) continue

            val tabX = startX + index * TAB_WIDTH
            val tabY = y - TAB_OFFSET_Y

            RenderSystem.defaultBlendFunc()

            if (isSelected) {
                 guiGraphics.blit(CREATIVE_TABS_LOCATION, tabX, tabY, 0, 32, TAB_TEX_WIDTH, TAB_TEX_HEIGHT)
                 guiGraphics.renderItem(tab.icon, tabX + TAB_ICON_X, tabY + TAB_ICON_Y)
            } else {
                 guiGraphics.blit(CREATIVE_TABS_LOCATION, tabX, tabY, 0, 0, TAB_TEX_WIDTH, TAB_TEX_HEIGHT)
                 guiGraphics.renderItem(tab.icon, tabX + TAB_ICON_X, tabY + TAB_ICON_Y)
            }
        }
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        pGuiGraphics.drawString(font, title, titleLabelX, titleLabelY, COLOR_DEFAULT, false)
        pGuiGraphics.drawString(font, playerInventoryTitle, 8, GAP_Y, COLOR_DEFAULT, false)

        renderPagination(pGuiGraphics, pMouseX, pMouseY)

        val balanceText = Component.translatable("gui.score.shop.balance", ScoreFormatter.formatBalanceAccurate(clientBalance.toLong()))
        val xPos = imageWidth - font.width(balanceText) - 6
        pGuiGraphics.drawString(font, balanceText, xPos, titleLabelY, COLOR_DEFAULT, false)
    }

    private fun renderPagination(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)

        if (clientTab !in tabs.indices) return
        val totalItems = tabs[clientTab].products.size
        val totalPages = (totalItems + 26) / 27

        val y = GAP_Y
        val margin = PAGINATION_MARGIN
        val btnW = PAGINATION_BTN_WIDTH
        val spacing = PAGINATION_SPACING

        val text = Component.literal("${clientPage + 1} / $totalPages")
        val textWidth = font.width(text)

        val nextX = imageWidth - margin - btnW
        val textX = nextX - spacing - textWidth
        val prevX = textX - spacing - btnW
        val btnY = y - 1

        guiGraphics.drawString(font, text, textX, y, COLOR_DEFAULT, false)

        val localMouseX = mouseX - leftPos
        val localMouseY = mouseY - topPos

        if (clientPage > 0) {
            val isHovered = localMouseX >= prevX && localMouseX <= prevX + PAGINATION_BTN_WIDTH && localMouseY >= btnY && localMouseY <= btnY + PAGINATION_BTN_WIDTH
            guiGraphics.drawString(font, "<", prevX, btnY, if (isHovered) COLOR_HOVERED.toInt() else COLOR_DEFAULT, false)
        }

        if (clientPage < totalPages - 1) {
             val isHovered = localMouseX >= nextX && localMouseX <= nextX + PAGINATION_BTN_WIDTH && localMouseY >= btnY && localMouseY <= btnY + PAGINATION_BTN_WIDTH
             guiGraphics.drawString(font, ">", nextX, btnY, if (isHovered) COLOR_HOVERED.toInt() else COLOR_DEFAULT, false)
        }
    }

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (handleTabClick(pMouseX, pMouseY)) return true
        if (handlePaginationClick(pMouseX, pMouseY)) return true
        return super.mouseClicked(pMouseX, pMouseY, pButton)
    }

    private fun handleTabClick(mouseX: Double, mouseY: Double): Boolean {
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)
        val x = leftPos
        val y = topPos

        val startX = x + TAB_OFFSET_X

        for (index in tabs.indices) {
            val tabX = startX + index * TAB_WIDTH
            val tabY = y - TAB_OFFSET_Y

            if (mouseX >= tabX && mouseX <= tabX + TAB_WIDTH && mouseY >= tabY && mouseY <= tabY + TAB_CLICK_HEIGHT) {
                if (clientTab != index) {
                    ScoreNetwork.CHANNEL.sendToServer(ShopActionPacket(index, 0))
                    menu.handleClientAction(index, 0)
                }
                return true
            }
        }
        return false
    }

    private fun handlePaginationClick(mouseX: Double, mouseY: Double): Boolean {
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)

        if (clientTab !in tabs.indices) return false
        val totalItems = tabs[clientTab].products.size
        val totalPages = (totalItems + 26) / 27

        val margin = PAGINATION_MARGIN
        val btnW = PAGINATION_BTN_WIDTH
        val spacing = PAGINATION_SPACING
        val text = Component.literal("${clientPage + 1} / $totalPages")
        val textWidth = font.width(text)

        val nextX = leftPos + imageWidth - margin - btnW
        val textX = nextX - spacing - textWidth
        val prevX = textX - spacing - btnW
        val btnY = topPos + GAP_Y - 1

        if (clientPage > 0 && mouseX >= prevX && mouseX <= prevX + PAGINATION_BTN_WIDTH && mouseY >= btnY && mouseY <= btnY + PAGINATION_BTN_WIDTH) {
            ScoreNetwork.CHANNEL.sendToServer(ShopActionPacket(clientTab, clientPage - 1))
            menu.handleClientAction(clientTab, clientPage - 1)
            return true
        }

        if (clientPage < totalPages - 1 && mouseX >= nextX && mouseX <= nextX + PAGINATION_BTN_WIDTH && mouseY >= btnY && mouseY <= btnY + PAGINATION_BTN_WIDTH) {
            ScoreNetwork.CHANNEL.sendToServer(ShopActionPacket(clientTab, clientPage + 1))
            menu.handleClientAction(clientTab, clientPage + 1)
            return true
        }

        return false
    }

    private fun renderStatus(guiGraphics: GuiGraphics) {
        if (statusTimer <= 0) return
        val msg = statusMessage ?: return

        val fadeTime = 20
        val alpha = if (statusTimer > fadeTime) 1.0f else statusTimer.toFloat() / fadeTime.toFloat()

        val x = (width - font.width(msg)) / 2
        val y = (height - imageHeight) / 2 - 42

        val color = (255 * alpha).toInt() shl 24 or 0xFFFFFF

        RenderSystem.enableBlend()
        guiGraphics.drawString(font, msg, x, y, color)
        RenderSystem.disableBlend()
        
        statusTimer--
    }

    /**
     * Обрабатывает результат транзакции, полученный через пакет.
     */
    fun handleTransactionResult(result: ShopTransactionResult) {
        statusTimer = 100
        
        statusMessage = when (result) {
            ShopTransactionResult.SUCCESS -> 
                Component.translatable("gui.score.shop.transaction.success")
                    .withStyle(net.minecraft.ChatFormatting.GREEN)
            ShopTransactionResult.NOT_ENOUGH_MONEY -> 
                Component.translatable("gui.score.shop.transaction.not_enough_money")
                    .withStyle(net.minecraft.ChatFormatting.RED)
            ShopTransactionResult.NO_SPACE -> 
                Component.translatable("gui.score.shop.transaction.no_space")
                    .withStyle(net.minecraft.ChatFormatting.RED)
            ShopTransactionResult.PERMISSION_DENIED -> 
                Component.translatable("gui.score.shop.transaction.permission_denied")
                    .withStyle(net.minecraft.ChatFormatting.RED)
            ShopTransactionResult.WORLD_NOT_LOADED -> 
                Component.translatable("gui.score.shop.transaction.world_not_loaded")
                    .withStyle(net.minecraft.ChatFormatting.RED)
            ShopTransactionResult.ENTITY_SPAWN_FAILED -> 
                Component.translatable("gui.score.shop.transaction.entity_spawn_failed")
                    .withStyle(net.minecraft.ChatFormatting.RED)
            is ShopTransactionResult.EntitySpawned -> 
                Component.literal("Ваш ${result.entityName} появился на платформе ${result.platformName}")
                    .withStyle(net.minecraft.ChatFormatting.GREEN)
            is ShopTransactionResult.SPAWN_PLATFORM_OCCUPIED -> {
                val categories = result.categories.joinToString(", ")
                Component.literal("Не удалось найти свободную платформу типа $categories. Освободите хотя бы одну, чтобы совершить покупку")
                    .withStyle(net.minecraft.ChatFormatting.RED)
            }
            is ShopTransactionResult.NO_SPAWN_PLATFORMS -> {
                val categories = result.categories.joinToString(", ")
                Component.literal("Не настроены платформы спавна для категорий: $categories")
                    .withStyle(net.minecraft.ChatFormatting.RED)
            }
        }
    }

    /**
     * Обновляет баланс игрока на клиенте.
     */
    fun updateBalance(balance: Int) {
        clientBalance = balance
    }

    /**
     * Обновляет состояние магазина (вкладка и страница).
     */
    fun updateShopState(tabIndex: Int, pageIndex: Int) {
        clientTab = tabIndex
        clientPage = pageIndex
    }

    /**
     * Обновляет содержимое магазина.
     * Вызывается при получении обновленных вкладок с сервера (например, после смены команды).
     */
    fun refreshShopContent() {
        menu.refreshShopContent()
        // Сбрасываем на первую страницу первой вкладки для безопасности
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)
        if (tabs.isNotEmpty()) {
            val currentTab = menu.getTab()
            if (currentTab >= tabs.size) {
                // Текущая вкладка больше не существует, переключаемся на первую
                menu.handleClientAction(0, 0)
            } else {
                // Текущая вкладка существует, просто перезагружаем её
                menu.refreshShopContent()
            }
        }
    }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        RenderSystem.enableBlend()

        // Render unselected tabs FIRST (behind bg)
        renderTabs(pGuiGraphics, false)

        RenderSystem.setShader(GameRenderer::getPositionTexShader)
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f)
        RenderSystem.setShaderTexture(0, TEXTURE)
        val x = (width - imageWidth) / 2
        val y = (height - imageHeight) / 2

        // Draw top part (container slots) - 3 rows
        pGuiGraphics.blit(TEXTURE, x, y, 0, 0, imageWidth, 3 * 18 + 17)
        // Draw bottom part (player inventory)
        pGuiGraphics.blit(TEXTURE, x, y + 3 * 18 + 17, 0, 126, imageWidth, 96)

        // Render selected tab LAST (over bg)
        renderTabs(pGuiGraphics, true)

        RenderSystem.disableBlend()
    }
}