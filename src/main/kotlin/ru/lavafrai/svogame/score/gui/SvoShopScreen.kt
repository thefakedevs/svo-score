package ru.lavafrai.svogame.score.gui

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Inventory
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
    private var lastStatus = 0
    private var statusMessage: Component? = null
    private var statusTimer = 0
    private var clientBalance = 0 // Полный баланс (Int32), передается через пакет

    override fun init() {
        super.init()
        // No widgets needed if handling manual clicks
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        renderBackground(pGuiGraphics)
        checkStatus()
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

    // Replace renderTabs with integration in renderBg for layering
    private fun renderTabs(guiGraphics: GuiGraphics, selected: Boolean) {
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)
        val currentTab = menu.getTab()
        val x = (width - imageWidth) / 2
        val y = (height - imageHeight) / 2 + 1

        val startX = x + TAB_OFFSET_X

        for ((index, tab) in tabs.withIndex()) {
            val isSelected = index == currentTab
            if (isSelected != selected) continue // Render only matching phase

            val tabX = startX + index * TAB_WIDTH
            val tabY = y - TAB_OFFSET_Y

            // Texture coords for tabs.png
            // u=0/28, v=0 (Top tabs)
            // Selected: u=28 (Column 2), v=0. Height 32.
            // Unselected: u=0 (Column 1), v=0. Height 28? (Actually usually drawn at y offset + delta)

            // Standard vanilla logic approximately:
            // Unselected: blit(x, y + 4, 0, 0, 28, 28) (shifted down by 4, h=28) -> connects to top?
            // Selected: blit(x, y-something, 28, 0, 28, 32)

            // To fix Glitching, use RenderSystem.defaultBlendFunc()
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
        // super.renderLabels(pGuiGraphics, pMouseX, pMouseY) // Do not call super to avoid overlap and custom layout

        // Draw standard titles manually if desired
        pGuiGraphics.drawString(font, title, titleLabelX, titleLabelY, COLOR_DEFAULT, false)
        // pGuiGraphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false) // Replaced by balance/pagination row
        pGuiGraphics.drawString(font, playerInventoryTitle, 8, GAP_Y, COLOR_DEFAULT, false) // Left aligned

        // Draw Pagination
        renderPagination(pGuiGraphics, pMouseX, pMouseY)

        val balanceText = Component.translatable("gui.score.shop.balance", clientBalance)
        val xPos = imageWidth - font.width(balanceText) - 6
        pGuiGraphics.drawString(font, balanceText, xPos, titleLabelY, COLOR_DEFAULT, false)
    }

    private fun renderPagination(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)
        val currentTab = menu.getTab()
        val currentPage = menu.getPage()

        if (currentTab !in tabs.indices) return
        val totalItems = tabs[currentTab].products.size
        val totalPages = (totalItems + 26) / 27

        // Right alignment coordinates
        val y = GAP_Y // Gap row
        val margin = PAGINATION_MARGIN
        val btnW = PAGINATION_BTN_WIDTH
        val spacing = PAGINATION_SPACING

        val text = Component.literal("${currentPage + 1} / $totalPages")
        val textWidth = font.width(text)

        val nextX = imageWidth - margin - btnW
        val textX = nextX - spacing - textWidth
        val prevX = textX - spacing - btnW
        val btnY = y - 1

        guiGraphics.drawString(font, text, textX, y, COLOR_DEFAULT, false)

        val localMouseX = mouseX - leftPos
        val localMouseY = mouseY - topPos

        if (currentPage > 0) {
            val isHovered = localMouseX >= prevX && localMouseX <= prevX + PAGINATION_BTN_WIDTH && localMouseY >= btnY && localMouseY <= btnY + PAGINATION_BTN_WIDTH
            guiGraphics.drawString(font, "<", prevX, btnY, if (isHovered) COLOR_HOVERED.toInt() else COLOR_DEFAULT, false)
        }

        if (currentPage < totalPages - 1) {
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

            // Hitbox
            if (mouseX >= tabX && mouseX <= tabX + TAB_WIDTH && mouseY >= tabY && mouseY <= tabY + TAB_CLICK_HEIGHT) {
                if (menu.getTab() != index) {
                    ScoreNetwork.CHANNEL.sendToServer(ShopActionPacket(index, 0))
                    // Optimistic update
                    menu.handleClientAction(index, 0)
                }
                return true
            }
        }
        return false
    }

    private fun handlePaginationClick(mouseX: Double, mouseY: Double): Boolean {
        val tabs = menu.blockEntity.getVisibleTabs(menu.player)
        val currentTab = menu.getTab()
        val currentPage = menu.getPage()

        if (currentTab !in tabs.indices) return false
        val totalItems = tabs[currentTab].products.size
        val totalPages = (totalItems + 26) / 27

        // Match renderPagination coordinates
        val margin = PAGINATION_MARGIN
        val btnW = PAGINATION_BTN_WIDTH
        val spacing = PAGINATION_SPACING
        val text = Component.literal("${currentPage + 1} / $totalPages")
        val textWidth = font.width(text)

        val nextX = leftPos + imageWidth - margin - btnW
        val textX = nextX - spacing - textWidth
        val prevX = textX - spacing - btnW
        val btnY = topPos + GAP_Y - 1

        // Prev
        if (currentPage > 0 && mouseX >= prevX && mouseX <= prevX + PAGINATION_BTN_WIDTH && mouseY >= btnY && mouseY <= btnY + PAGINATION_BTN_WIDTH) {
            ScoreNetwork.CHANNEL.sendToServer(ShopActionPacket(currentTab, currentPage - 1))
            menu.handleClientAction(currentTab, currentPage - 1)
            return true
        }

        // Next
        if (currentPage < totalPages - 1 && mouseX >= nextX && mouseX <= nextX + PAGINATION_BTN_WIDTH && mouseY >= btnY && mouseY <= btnY + PAGINATION_BTN_WIDTH) {
            ScoreNetwork.CHANNEL.sendToServer(ShopActionPacket(currentTab, currentPage + 1))
            menu.handleClientAction(currentTab, currentPage + 1)
            return true
        }

        return false
    }

    private fun renderStatus(guiGraphics: GuiGraphics) {
        if (statusTimer <= 0) return
        val msg = statusMessage ?: return

        // Animation
        val fadeTime = 20
        val alpha = if (statusTimer > fadeTime) 1.0f else statusTimer.toFloat() / fadeTime.toFloat()
        val floatOffset = (100 - statusTimer) * 0.2f

        val x = (width - font.width(msg)) / 2
        val y = (height - imageHeight) / 2 - 42// - floatOffset

        val color = (255 * alpha).toInt() shl 24 or 0xFFFFFF

        RenderSystem.enableBlend()
        guiGraphics.drawString(font, msg, x, y.toInt(), color)
        RenderSystem.disableBlend()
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
            ShopTransactionResult.WORLD_NOT_LOADED -> Component.translatable("gui.score.shop.transaction.world_not_loaded").withStyle(net.minecraft.ChatFormatting.RED)
            ShopTransactionResult.ENTITY_SPAWN_FAILED -> Component.translatable("gui.score.shop.transaction.entity_spawn_failed").withStyle(net.minecraft.ChatFormatting.RED)
            is ShopTransactionResult.EntitySpawned -> Component.literal("Ваш ${status.entityName} появился на платформе ${status.platformName}").withStyle(net.minecraft.ChatFormatting.GREEN)
            is ShopTransactionResult.SPAWN_PLATFORM_OCCUPIED -> {
                val categories = status.categories.joinToString(", ")
                Component.literal("Не удалось найти свободную платформу типа $categories. Освободите хотя бы одну, чтобы совершить покупку").withStyle(net.minecraft.ChatFormatting.RED)
            }
            is ShopTransactionResult.NO_SPAWN_PLATFORMS -> {
                val categories = status.categories.joinToString(", ")
                Component.literal("Не настроены платформы спавна для категорий: $categories").withStyle(net.minecraft.ChatFormatting.RED)
            }
        }
    }

    /**
     * Обрабатывает результат транзакции, полученный через пакет.
     * Этот метод вызывается из Handler пакета ShopTransactionResultPacket.
     * 
     * @param result Результат транзакции для отображения
     */
    fun handleTransactionResult(result: ShopTransactionResult) {
        statusTimer = 100 // 5 секунд
        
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
     * Этот метод вызывается из Handler пакета PlayerBalancePacket.
     *
     * @param balance Новое значение баланса (полное Int32 значение)
     */
    fun updateBalance(balance: Int) {
        clientBalance = balance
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