package ru.lavafrai.svogame.score.gui

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ClickType
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import ru.lavafrai.svogame.score.client.AssetIconGuiRenderer
import ru.lavafrai.svogame.score.economy.ShopTabPlacement
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopActionPacket
import ru.lavafrai.svogame.score.network.packets.LoadoutActionPacket
import ru.lavafrai.svogame.score.loadout.LoadoutAction
import yalter.mousetweaks.api.MouseTweaksIgnore

@MouseTweaksIgnore
class SvoShopScreen(
    menu: SvoShopMenu,
    playerInventory: Inventory,
    title: Component,
) : AbstractContainerScreen<SvoShopMenu>(menu, playerInventory, title) {
    private companion object {
        const val TAB_WIDTH = 27
        const val TAB_HEIGHT = 28
        const val TAB_CLICK_HEIGHT = 32
        const val TAB_OFFSET_Y = 29
        const val TAB_ICON_X = 5
        const val TAB_ICON_Y = 8
        const val TAB_TEX_WIDTH = 26
        const val TAB_TEX_HEIGHT = 31
        const val RIGHT_TAB_OFFSET_X = 4
        const val RIGHT_TAB_SPACING = 3
        const val PAGINATION_LABEL_Y = 73
        const val PAGINATION_MARGIN = 6
        const val PAGINATION_BUTTON_WIDTH = 8
        const val PAGINATION_SPACING = 6
        const val COLOR_DEFAULT = 0x404040
        const val COLOR_HOVERED = 0xFF45A5FF.toInt()
    }

    private val texture = SHOP_TEXTURE
    private lateinit var loadoutRows: LoadoutRows
    private var saving = false

    override fun init() {
        super.init()
        loadoutRows = LoadoutRows(leftPos, topPos, true, { addRenderableWidget(it) }) { view, action ->
            saving = action == LoadoutAction.SAVE || action == LoadoutAction.REPLACE
            SvoShopNetwork.sendToServer(LoadoutActionPacket(view.token, action))
        }
    }

    override fun keyPressed(key: Int, scanCode: Int, modifiers: Int): Boolean {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && loadoutRows.cancelConfirmation()) return true
        return super.keyPressed(key, scanCode, modifiers)
    }
    private val topTab = tabSprites("top")
    private val sideTab = tabSprites("bottom")

    private fun tabSprites(edge: String) = listOf("unselected", "selected").map { state ->
        ResourceLocation.withDefaultNamespace("container/creative_inventory/tab_${edge}_${state}_1")
    }
    private var statusMessage: Component? = null
    private var statusTimer = 0

    override fun render(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val snapshot = menu.currentSnapshot()
        loadoutRows.update(snapshot.loadouts.takeUnless { snapshot.loading }, menu.carried.isEmpty)
        super.render(guiGraphics, mouseX, mouseY, partialTick)
        renderShopEntries(guiGraphics)
        renderAssetEntryIcons(guiGraphics)
        renderEntryCounts(guiGraphics)
        renderTabTooltips(guiGraphics, mouseX, mouseY)
        renderTooltip(guiGraphics, mouseX, mouseY)
        renderStatus(guiGraphics)
        renderLoadingState(guiGraphics)
        loadoutRows.renderDetails(guiGraphics, font, mouseX, mouseY)
    }

    override fun renderTooltip(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val icon = hoveredSlot?.let(menu::shopEntry)?.icon
        if (icon == null || !icon.has(DataComponents.HIDE_ADDITIONAL_TOOLTIP)) {
            super.renderTooltip(guiGraphics, mouseX, mouseY)
            return
        }
        if (!menu.carried.isEmpty || menu.currentSnapshot().loading || icon.isEmpty) return

        // A gun used as an icon can supply a second tooltip image as well as extra text.
        // Render just the catalogue components, with no item context for tooltip hooks.
        val lines = buildList {
            add(icon.get(DataComponents.CUSTOM_NAME) ?: icon.hoverName)
            for (line in icon.get(DataComponents.LORE)?.lines().orEmpty()) {
                add(Component.empty().withStyle(ChatFormatting.GRAY).append(line))
            }
        }
        guiGraphics.renderComponentTooltip(font, lines, mouseX, mouseY, ItemStack.EMPTY)
    }

    override fun renderLabels(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        guiGraphics.drawString(font, playerInventoryTitle, 8, PAGINATION_LABEL_Y, COLOR_DEFAULT, false)

        shopHeader(guiGraphics, font, if (menu.currentSnapshot().loadouts == null) title else loadoutText("tab"), 0, 0)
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
        if (menu.currentSnapshot().loadouts != null)
            guiGraphics.fill(x + 7, y + 17, x + 169, y + 71, 0xFFC6C6C6.toInt())

        renderTabs(guiGraphics, true)
        RenderSystem.disableBlend()
    }

    // Always consume the event, even at the ends. Inventory helpers must never turn it into PICKUP.
    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, vertical: Double): Boolean {
        val view = menu.currentSnapshot()
        if (view.loading || !menu.carried.isEmpty) return true
        val tab = view.tabs.getOrNull(view.selectedTab) ?: return true
        val page = when {
            vertical < 0 -> view.selectedPage + 1
            vertical > 0 -> view.selectedPage - 1
            else -> return true
        }
        if (page in 0 until tab.pageCount) requestView(view.selectedTab, page)
        return true
    }

    override fun slotClicked(slot: Slot?, slotId: Int, button: Int, clickType: ClickType) {
        if (menu.isShopSlot(slot?.index ?: slotId)) return
        super.slotClicked(slot, slotId, button, clickType)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (menu.currentSnapshot().loadouts != null && isHovering(7, 17, 162, 54, mouseX, mouseY)) {
            if (button == 0 && !hasShiftDown() && menu.carried.isEmpty && !menu.currentSnapshot().loading)
                super.mouseClicked(mouseX, mouseY, button)
            return true
        }
        val product = menu.slots.firstOrNull {
            menu.isShopSlot(it.index) && isHovering(it.x, it.y, 16, 16, mouseX, mouseY)
        }
        if (product != null) {
            if (button == 0 && !hasShiftDown() && menu.carried.isEmpty &&
                !menu.currentSnapshot().loading && product.hasItem()) {
                super.slotClicked(product, product.index, 0, ClickType.PICKUP)
            }
            return true
        }
        if (button == 0 && (handleTabClick(mouseX, mouseY) || handlePaginationClick(mouseX, mouseY))) return true
        return super.mouseClicked(mouseX, mouseY, button)
    }

    fun handleTransactionResult(result: ShopTransactionResult) {
        statusTimer = 100
        statusMessage = when (result) {
            ShopTransactionResult.Success ->
                (if (saving) loadoutText("saved_ok") else Component.translatable("gui.svoshop.shop.transaction.success"))
                    .withStyle(ChatFormatting.GREEN)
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
                Component.translatable(result.translationKey, *result.args.toTypedArray()).withStyle(ChatFormatting.RED)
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
        saving = false
    }

    private fun renderTabTooltips(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        menu.currentSnapshot().tabs.forEachIndexed { index, tab ->
            val bounds = tabBounds(index) ?: return@forEachIndexed
            if (mouseX in bounds.x..(bounds.x + bounds.width) && mouseY in bounds.y..(bounds.y + bounds.height)) {
                guiGraphics.renderTooltip(font, tab.name, mouseX, mouseY)
            }
        }
    }

    private fun renderTabs(guiGraphics: GuiGraphics, selected: Boolean) {
        val snapshot = menu.currentSnapshot()
        val topTabY = topPos - TAB_OFFSET_Y + 1

        var topIndex = 0
        var rightIndex = 0
        snapshot.tabs.forEachIndexed { index, tab ->
            val isSelected = index == snapshot.selectedTab
            if (isSelected != selected) {
                if (tab.placement == ShopTabPlacement.RIGHT) rightIndex++ else topIndex++
                return@forEachIndexed
            }

            val tabX: Int
            val tabY: Int
            if (tab.placement == ShopTabPlacement.RIGHT) {
                tabX = leftPos + imageWidth + RIGHT_TAB_OFFSET_X
                tabY = topPos + 4 + rightIndex * (TAB_HEIGHT + RIGHT_TAB_SPACING)
                rightIndex++
            } else {
                tabX = leftPos + topIndex * TAB_WIDTH
                tabY = topTabY
                topIndex++
            }
            if (tab.placement == ShopTabPlacement.RIGHT) {
                guiGraphics.pose().pushPose()

                guiGraphics.pose().translate(
                    tabX + TAB_TEX_HEIGHT / 2f - 8.5f,
                    tabY + TAB_TEX_WIDTH / 2f - 4,
                    0f
                )
                guiGraphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-90f))
                guiGraphics.pose().scale(-1f, 1f, 1f)
                RenderSystem.disableCull()

                guiGraphics.blitSprite(
                    sideTab[if (isSelected) 1 else 0],
                    -TAB_TEX_WIDTH / 2,
                    -TAB_TEX_HEIGHT / 2,
                    TAB_TEX_WIDTH,
                    TAB_TEX_HEIGHT
                )

                RenderSystem.enableCull()
                guiGraphics.pose().popPose()

                val iconX = if (isSelected) tabX + TAB_ICON_X - 3 else tabX + TAB_ICON_X - 6
                val iconY = tabY + TAB_ICON_Y - 7
                renderTabIcon(guiGraphics, tab.icon, iconX, iconY)
            } else {
                guiGraphics.blitSprite(
                    topTab[if (isSelected) 1 else 0],
                    tabX,
                    tabY,
                    TAB_TEX_WIDTH,
                    TAB_TEX_HEIGHT
                )
                renderTabIcon(guiGraphics, tab.icon, tabX + TAB_ICON_X, tabY + TAB_ICON_Y)
            }
        }
    }

    private fun renderTabIcon(graphics: GuiGraphics, icon: ItemStack, x: Int, y: Int) {
        if (AssetIconGuiRenderer.render(graphics, icon, x, y)) return
        graphics.renderItem(icon, x, y)
        // SBW draws the vehicle itself in an IItemDecorator, just like in an inventory slot.
        graphics.renderItemDecorations(font, icon, x, y)
    }

    private fun renderPagination(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val snapshot = menu.currentSnapshot()
        val tab = snapshot.tabs.getOrNull(snapshot.selectedTab) ?: return
        val totalPages = tab.pageCount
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

        snapshot.tabs.forEachIndexed { index, _ ->
            val bounds = tabBounds(index) ?: return@forEachIndexed
            if (mouseX >= bounds.x && mouseX <= bounds.x + bounds.width && mouseY >= bounds.y && mouseY <= bounds.y + bounds.clickHeight) {
                if (snapshot.selectedTab != index) {
                    requestView(index, 0)
                }
                return true
            }
        }

        return false
    }

    private fun tabBounds(globalIndex: Int): TabBounds? {
        val snapshot = menu.currentSnapshot()
        val tab = snapshot.tabs.getOrNull(globalIndex) ?: return null
        return if (tab.placement == ShopTabPlacement.RIGHT) {
            val rightIndex = snapshot.tabs.take(globalIndex).count { it.placement == ShopTabPlacement.RIGHT }
            TabBounds(
                x = leftPos + imageWidth + RIGHT_TAB_OFFSET_X,
                y = topPos + 4 + rightIndex * (TAB_HEIGHT + RIGHT_TAB_SPACING),
                width = TAB_WIDTH,
                height = TAB_HEIGHT,
                clickHeight = TAB_HEIGHT,
            )
        } else {
            val topIndex = snapshot.tabs.take(globalIndex).count { it.placement == ShopTabPlacement.TOP }
            TabBounds(
                x = leftPos + topIndex * TAB_WIDTH,
                y = topPos - TAB_OFFSET_Y,
                width = TAB_WIDTH,
                height = TAB_HEIGHT,
                clickHeight = TAB_CLICK_HEIGHT,
            )
        }
    }

    private data class TabBounds(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val clickHeight: Int,
    )

    private fun handlePaginationClick(mouseX: Double, mouseY: Double): Boolean {
        val snapshot = menu.currentSnapshot()
        val tab = snapshot.tabs.getOrNull(snapshot.selectedTab) ?: return false
        val totalPages = tab.pageCount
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
            requestView(snapshot.selectedTab, snapshot.selectedPage - 1)
            return true
        }

        if (snapshot.selectedPage < totalPages - 1 &&
            mouseX >= nextX && mouseX <= nextX + PAGINATION_BUTTON_WIDTH &&
            mouseY >= buttonY && mouseY <= buttonY + PAGINATION_BUTTON_WIDTH
        ) {
            requestView(snapshot.selectedTab, snapshot.selectedPage + 1)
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

    private fun requestView(tab: Int, page: Int) {
        val current = menu.currentSnapshot()
        if (current.loading) return
        menu.applySnapshot(current.copy(loading = true))
        SvoShopNetwork.sendToServer(SvoShopActionPacket(tab, page))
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
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(0.0f, 0.0f, 20.0f)
            if (!AssetIconGuiRenderer.render(guiGraphics, entry.icon, x, y)) {
                guiGraphics.renderItem(entry.icon, x, y)
            }
            guiGraphics.pose().popPose()
        }
    }

    private fun renderAssetEntryIcons(guiGraphics: GuiGraphics) {
        val snapshot = menu.currentSnapshot()
        snapshot.pageEntries.forEachIndexed { index, entry ->
            if (entry.icon.isEmpty) {
                return@forEachIndexed
            }

            val x = leftPos + 8 + (index % 9) * 18
            val y = topPos + 18 + (index / 9) * 18
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(0.0f, 0.0f, 220.0f)
            AssetIconGuiRenderer.render(guiGraphics, entry.icon, x, y)
            guiGraphics.pose().popPose()
        }
    }
}
