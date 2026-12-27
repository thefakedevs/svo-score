package ru.lavafrai.svogame.score.gui

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.logging.LogUtils
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import ru.lavafrai.svogame.score.client.AssetIconGuiRenderer
import ru.lavafrai.svogame.score.client.ClientAssetIconCache
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.CasinoActionPacket
import ru.lavafrai.svogame.score.shop.CasinoView
import kotlin.math.max
import kotlin.math.min

class CasinoScreen(
    menu: CasinoMenu,
    playerInventory: Inventory,
    title: Component,
) : AbstractContainerScreen<CasinoMenu>(menu, playerInventory, title) {
    private companion object {
        val logger = LogUtils.getLogger()
        const val COLOR_DEFAULT = 0x404040
        const val COLOR_MUTED = 0x606060
        const val COLOR_HOVERED = 0xFF45A5FF.toInt()
        const val COLOR_VANILLA_BG = 0xFFC6C6C6.toInt()
        const val COLOR_VANILLA_DARK = 0xFF555555.toInt()
        const val COLOR_VANILLA_LIGHT = 0xFFFFFFFF.toInt()
        const val LIST_SLOT_SECTION_HEIGHT = 3 * 18 + 17
        const val LIST_BOTTOM_BORDER_HEIGHT = 7
        const val LIST_IMAGE_HEIGHT = LIST_SLOT_SECTION_HEIGHT + LIST_BOTTOM_BORDER_HEIGHT
        const val LIST_IMAGE_WIDTH = 176
        const val EMPTY_IMAGE_WIDTH = 264
        const val EMPTY_IMAGE_HEIGHT = 112
        const val EMPTY_TEXT_WIDTH = 220
        const val EMPTY_WEBSITE_URL = "https://svocraft.xyz"
        const val DETAIL_IMAGE_WIDTH = 264
        const val DETAIL_IMAGE_HEIGHT = 166
        const val PAGE_SIZE = 27
        const val PAGINATION_Y = 7
        const val BUTTON_HEIGHT = 18
        const val SLOT_GRID_Y = 18
        const val DETAIL_IMAGE_X = 8
        const val DETAIL_IMAGE_Y = 24
        const val DETAIL_IMAGE_SIZE = 48
        const val DETAIL_ICON_SIZE = 32
        const val DETAIL_TITLE_X = 72
        const val DETAIL_TITLE_Y = 8
        const val DESCRIPTION_X = 72
        const val DESCRIPTION_Y = 20
        const val DESCRIPTION_WIDTH = 182
        const val DESCRIPTION_MAX_LINES = 4
        const val DROP_AREA_X = 72
        const val DROP_AREA_Y = 80
        const val DROP_AREA_WIDTH = 174
        const val DROP_AREA_HEIGHT = 54
        const val DROP_ROW_HEIGHT = 18
        const val DROP_NAME_WIDTH = 154
        const val SCROLLBAR_WIDTH = 6
    }

    private val texture = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/container/generic_54.png")
    private var dropScrollOffset = 0
    private var lastSnapshotVersion = -1L
    private var lastDetailId = ""
    private var lastPrefetchedDetailId = ""
    private var lastPrefetchedVersion = -1L

    init {
        imageWidth = LIST_IMAGE_WIDTH
        imageHeight = LIST_IMAGE_HEIGHT
    }

    override fun render(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        syncPageSize()
        val snapshot = menu.currentSnapshot()
        when (snapshot.view) {
            CasinoView.LIST -> {
                if (isEmptyLootboxPage(snapshot)) {
                    renderTransparentBackground(guiGraphics)
                    renderEmptyListPage(guiGraphics, mouseX, mouseY)
                } else {
                    renderList(guiGraphics, mouseX, mouseY, partialTick)
                }
            }
            CasinoView.DETAIL -> renderDetail(guiGraphics, mouseX, mouseY, partialTick)
        }
    }

    override fun renderLabels(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        syncDropScroll()
        when (menu.currentSnapshot().view) {
            CasinoView.LIST -> renderListLabels(guiGraphics, mouseX, mouseY)
            CasinoView.DETAIL -> renderDetailLabels(guiGraphics, mouseX, mouseY)
        }
    }

    override fun renderBg(guiGraphics: GuiGraphics, partialTick: Float, mouseX: Int, mouseY: Int) {
        when (menu.currentSnapshot().view) {
            CasinoView.LIST -> renderListBackground(guiGraphics)
            CasinoView.DETAIL -> renderDetailBackground(guiGraphics, mouseX, mouseY)
        }
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        return when (menu.currentSnapshot().view) {
            CasinoView.LIST -> handleListMouseClicked(mouseX, mouseY, button)
            CasinoView.DETAIL -> handleDetailMouseClicked(mouseX, mouseY, button)
        }
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontal: Double, delta: Double): Boolean {
        val snapshot = menu.currentSnapshot()
        if (snapshot.view == CasinoView.DETAIL && isDropAreaHovered(mouseX, mouseY)) {
            val maxScroll = maxDropScroll()
            if (maxScroll > 0) {
                dropScrollOffset = (dropScrollOffset - delta.toInt()).coerceIn(0, maxScroll)
                return true
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, delta)
    }

    private fun renderList(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.render(guiGraphics, mouseX, mouseY, partialTick)
        renderAssetEntryIcons(guiGraphics)
        renderEntryCounts(guiGraphics)
        renderTooltip(guiGraphics, mouseX, mouseY)
        renderLoadingState(guiGraphics)
    }

    private fun renderDetail(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.render(guiGraphics, mouseX, mouseY, partialTick)
        renderTooltip(guiGraphics, mouseX, mouseY)
        renderLoadingState(guiGraphics)
    }

    private fun renderListBackground(guiGraphics: GuiGraphics) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader)
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f)
        RenderSystem.setShaderTexture(0, texture)

        guiGraphics.blit(texture, leftPos, topPos, 0, 0, imageWidth, LIST_SLOT_SECTION_HEIGHT)
        guiGraphics.blit(texture, leftPos, topPos + LIST_SLOT_SECTION_HEIGHT, 0, 215, imageWidth, LIST_BOTTOM_BORDER_HEIGHT)
    }

    private fun renderDetailPageBackground(guiGraphics: GuiGraphics) {
        renderPageBackground(guiGraphics, imageHeight)
    }

    private fun renderPageBackground(guiGraphics: GuiGraphics, height: Int) {
        guiGraphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + height, COLOR_VANILLA_BG)
        guiGraphics.hLine(leftPos, leftPos + imageWidth - 1, topPos, COLOR_VANILLA_LIGHT)
        guiGraphics.vLine(leftPos, topPos, topPos + height - 1, COLOR_VANILLA_LIGHT)
        guiGraphics.hLine(leftPos, leftPos + imageWidth - 1, topPos + height - 1, COLOR_VANILLA_DARK)
        guiGraphics.vLine(leftPos + imageWidth - 1, topPos, topPos + height - 1, COLOR_VANILLA_DARK)
    }

    private fun handleListMouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (isEmptyLootboxPage()) {
            if (isEmptyWebsiteHovered(mouseX, mouseY)) {
                handleComponentClicked(emptyWebsiteStyle())
            }
            return true
        }
        if (handlePaginationClick(mouseX, mouseY)) {
            return true
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    private fun handleDetailMouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (handleBackClick(mouseX, mouseY)) {
            return true
        }
        if (handleOpenClick(mouseX, mouseY)) {
            return true
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    private fun renderListLabels(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        guiGraphics.drawString(font, Component.translatable("gui.svoshop.casino.title"), titleLabelX, titleLabelY, COLOR_DEFAULT, false)
        renderPagination(guiGraphics, mouseX, mouseY)
    }

    private fun renderDetailLabels(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val detail = menu.currentSnapshot().detail
        renderBackButton(guiGraphics, mouseX, mouseY)
        if (detail == null) {
            return
        }
        prefetchDetailIconsIfNeeded(detail)
        guiGraphics.drawString(font, Component.translatable("gui.svoshop.casino.available", detail.amount), 8, 74, COLOR_MUTED, false)

        renderLargeDetailIcon(guiGraphics, detail.icon)
        guiGraphics.drawString(font, detail.name, DETAIL_TITLE_X, DETAIL_TITLE_Y, COLOR_DEFAULT, false)
        renderDescription(guiGraphics, detail.description)
        guiGraphics.drawString(font, Component.translatable("gui.svoshop.casino.drops"), DROP_AREA_X, 68, COLOR_DEFAULT, false)
        renderDropList(guiGraphics)
    }

    private fun renderDetailBackground(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        renderDetailPageBackground(guiGraphics)
        renderInset(guiGraphics, leftPos + DETAIL_IMAGE_X, topPos + DETAIL_IMAGE_Y, DETAIL_IMAGE_SIZE, DETAIL_IMAGE_SIZE)
        renderInset(guiGraphics, leftPos + DROP_AREA_X - 2, topPos + DROP_AREA_Y - 2, DROP_AREA_WIDTH + SCROLLBAR_WIDTH + 4, DROP_AREA_HEIGHT + 4)
        renderOpenButton(guiGraphics, mouseX, mouseY)
    }

    private fun renderBackButton(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val hovered = isBackHovered(mouseX.toDouble(), mouseY.toDouble())
        guiGraphics.drawString(font, "<", 8, 8, if (hovered) COLOR_HOVERED else COLOR_DEFAULT, false)
        guiGraphics.drawString(font, Component.translatable("gui.svoshop.casino.back"), 18, 8, if (hovered) COLOR_HOVERED else COLOR_DEFAULT, false)
    }

    private fun renderOpenButton(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val x = leftPos + 8
        val y = topPos + imageHeight - 26
        val hovered = isOpenHovered(mouseX.toDouble(), mouseY.toDouble())
        val fill = if (hovered) 0xFFE0E0E0.toInt() else 0xFFD0D0D0.toInt()
        guiGraphics.fill(x, y, x + imageWidth - 16, y + BUTTON_HEIGHT, fill)
        guiGraphics.hLine(x, x + imageWidth - 16, y, COLOR_VANILLA_LIGHT)
        guiGraphics.vLine(x, y, y + BUTTON_HEIGHT, COLOR_VANILLA_LIGHT)
        guiGraphics.hLine(x, x + imageWidth - 16, y + BUTTON_HEIGHT, COLOR_VANILLA_DARK)
        guiGraphics.vLine(x + imageWidth - 16, y, y + BUTTON_HEIGHT, COLOR_VANILLA_DARK)
        val text = Component.translatable("gui.svoshop.casino.open")
        guiGraphics.drawString(font, text, x + (imageWidth - 16 - font.width(text)) / 2, y + 5, COLOR_DEFAULT, false)
    }

    private fun renderPagination(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val snapshot = menu.currentSnapshot()
        val totalPages = max(1, (snapshot.totalEntries + PAGE_SIZE - 1) / PAGE_SIZE)
        val label = Component.literal("${snapshot.selectedPage + 1} / $totalPages")
        val labelWidth = font.width(label)
        val nextX = imageWidth - 8 - 8
        val labelX = nextX - 8 - labelWidth
        val prevX = labelX - 14

        guiGraphics.drawString(font, label, labelX, PAGINATION_Y, COLOR_DEFAULT, false)

        val localMouseX = mouseX - leftPos
        val localMouseY = mouseY - topPos
        if (snapshot.selectedPage > 0) {
            val hovered = localMouseX in prevX..(prevX + 8) && localMouseY in PAGINATION_Y..(PAGINATION_Y + 8)
            guiGraphics.drawString(font, "<", prevX, PAGINATION_Y, if (hovered) COLOR_HOVERED else COLOR_DEFAULT, false)
        }
        if (snapshot.selectedPage < totalPages - 1) {
            val hovered = localMouseX in nextX..(nextX + 8) && localMouseY in PAGINATION_Y..(PAGINATION_Y + 8)
            guiGraphics.drawString(font, ">", nextX, PAGINATION_Y, if (hovered) COLOR_HOVERED else COLOR_DEFAULT, false)
        }
    }

    private fun handlePaginationClick(mouseX: Double, mouseY: Double): Boolean {
        val snapshot = menu.currentSnapshot()
        val totalPages = max(1, (snapshot.totalEntries + PAGE_SIZE - 1) / PAGE_SIZE)
        if (totalPages <= 1) {
            return false
        }

        val label = Component.literal("${snapshot.selectedPage + 1} / $totalPages")
        val labelWidth = font.width(label)
        val nextX = leftPos + imageWidth - 8 - 8
        val labelX = nextX - 8 - labelWidth
        val prevX = labelX - 14
        val buttonY = topPos + PAGINATION_Y

        if (snapshot.selectedPage > 0 && mouseX >= prevX && mouseX <= prevX + 8 && mouseY >= buttonY && mouseY <= buttonY + 8) {
            SvoShopNetwork.sendToServer(CasinoActionPacket(CasinoActionPacket.PAGE, snapshot.selectedPage - 1, -1))
            return true
        }

        if (snapshot.selectedPage < totalPages - 1 && mouseX >= nextX && mouseX <= nextX + 8 && mouseY >= buttonY && mouseY <= buttonY + 8) {
            SvoShopNetwork.sendToServer(CasinoActionPacket(CasinoActionPacket.PAGE, snapshot.selectedPage + 1, -1))
            return true
        }

        return false
    }

    private fun handleBackClick(mouseX: Double, mouseY: Double): Boolean {
        if (!isBackHovered(mouseX, mouseY)) {
            return false
        }
        SvoShopNetwork.sendToServer(CasinoActionPacket(CasinoActionPacket.BACK, -1, -1))
        return true
    }

    private fun handleOpenClick(mouseX: Double, mouseY: Double): Boolean {
        if (!isOpenHovered(mouseX, mouseY)) {
            return false
        }
        SvoShopNetwork.sendToServer(CasinoActionPacket(CasinoActionPacket.OPEN, -1, -1))
        return true
    }

    private fun isBackHovered(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= leftPos + 6 && mouseX <= leftPos + 62 && mouseY >= topPos + 6 && mouseY <= topPos + 18
    }

    private fun isOpenHovered(mouseX: Double, mouseY: Double): Boolean {
        val x = leftPos + 8
        val y = topPos + imageHeight - 26
        return mouseX >= x && mouseX <= x + imageWidth - 16 && mouseY >= y && mouseY <= y + BUTTON_HEIGHT
    }

    private fun isDropAreaHovered(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= leftPos + DROP_AREA_X &&
            mouseX <= leftPos + DROP_AREA_X + DROP_AREA_WIDTH + SCROLLBAR_WIDTH &&
            mouseY >= topPos + DROP_AREA_Y &&
            mouseY <= topPos + DROP_AREA_Y + DROP_AREA_HEIGHT
    }

    private fun renderEntryCounts(guiGraphics: GuiGraphics) {
        val snapshot = menu.currentSnapshot()
        snapshot.pageEntries.forEachIndexed { index, entry ->
            val countText = entry.countText ?: return@forEachIndexed
            val x = leftPos + 8 + (index % 9) * 18
            val y = topPos + SLOT_GRID_Y + (index / 9) * 18
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(0.0f, 0.0f, 120.0f)
            guiGraphics.renderItemDecorations(font, entry.icon, x, y, countText)
            guiGraphics.pose().popPose()
        }
    }

    private fun renderDropList(guiGraphics: GuiGraphics) {
        val detail = menu.currentSnapshot().detail ?: return
        val drops = detail.drops
        val visibleRows = DROP_AREA_HEIGHT / DROP_ROW_HEIGHT
        val start = dropScrollOffset.coerceIn(0, max(0, drops.size - visibleRows))
        val end = min(drops.size, start + visibleRows)

        guiGraphics.enableScissor(
            leftPos + DROP_AREA_X,
            topPos + DROP_AREA_Y,
            leftPos + DROP_AREA_X + DROP_AREA_WIDTH,
            topPos + DROP_AREA_Y + DROP_AREA_HEIGHT,
        )
        for (index in start until end) {
            val drop = drops[index]
            val localY = DROP_AREA_Y + (index - start) * DROP_ROW_HEIGHT
            if (!AssetIconGuiRenderer.render(guiGraphics, drop.icon, DROP_AREA_X, localY)) {
                guiGraphics.renderItem(drop.icon, DROP_AREA_X, localY)
            }
            guiGraphics.drawString(font, ellipsize(drop.name.string, DROP_NAME_WIDTH), DROP_AREA_X + 20, localY + 1, COLOR_DEFAULT, false)
            val right = Component.literal("${drop.amountText.string} ${drop.chanceText.string}")
            guiGraphics.drawString(font, right, DROP_AREA_X + 20, localY + 10, COLOR_MUTED, false)
        }
        guiGraphics.disableScissor()
        renderDropScrollbar(guiGraphics, drops.size, visibleRows)
    }

    private fun prefetchDetailIconsIfNeeded(detail: ru.lavafrai.svogame.score.shop.CasinoLootboxDetailSnapshot) {
        val snapshot = menu.currentSnapshot()
        if (lastPrefetchedDetailId == detail.lootboxId && lastPrefetchedVersion == snapshot.version) {
            return
        }
        lastPrefetchedDetailId = detail.lootboxId
        lastPrefetchedVersion = snapshot.version
        logger.info(
            "Prefetching casino detail icons for lootbox '{}': case icon + {} drop icons",
            detail.lootboxId,
            detail.drops.size,
        )
        ClientAssetIconCache.prefetch(detail.icon)
        detail.drops.forEach { drop -> ClientAssetIconCache.prefetch(drop.icon) }
    }

    private fun renderLargeDetailIcon(guiGraphics: GuiGraphics, icon: ItemStack) {
        val x = DETAIL_IMAGE_X + (DETAIL_IMAGE_SIZE - DETAIL_ICON_SIZE) / 2
        val y = DETAIL_IMAGE_Y + (DETAIL_IMAGE_SIZE - DETAIL_ICON_SIZE) / 2
        if (AssetIconGuiRenderer.render(guiGraphics, icon, x, y, DETAIL_ICON_SIZE)) {
            return
        }

        val scale = DETAIL_ICON_SIZE / 16.0f
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(x.toFloat(), y.toFloat(), 0.0f)
        guiGraphics.pose().scale(scale, scale, 1.0f)
        guiGraphics.renderItem(icon, 0, 0)
        guiGraphics.pose().popPose()
    }

    private fun renderAssetEntryIcons(guiGraphics: GuiGraphics) {
        val snapshot = menu.currentSnapshot()
        snapshot.pageEntries.forEachIndexed { index, entry ->
            if (entry.icon.isEmpty) {
                return@forEachIndexed
            }

            val x = leftPos + 8 + (index % 9) * 18
            val y = topPos + SLOT_GRID_Y + (index / 9) * 18
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(0.0f, 0.0f, 220.0f)
            AssetIconGuiRenderer.render(guiGraphics, entry.icon, x, y)
            guiGraphics.pose().popPose()
        }
    }

    private fun renderDescription(guiGraphics: GuiGraphics, description: Component) {
        val text = description.string
        val lines = wrapText(text, DESCRIPTION_WIDTH)
        lines.take(DESCRIPTION_MAX_LINES).forEachIndexed { index, line ->
            val y = DESCRIPTION_Y + index * font.lineHeight
            if (index == DESCRIPTION_MAX_LINES - 1 && lines.size > DESCRIPTION_MAX_LINES) {
                val ellipsis = "..."
                val maxWidth = DESCRIPTION_WIDTH - textWidth(ellipsis)
                val trimmed = trimToWidth(line, maxWidth)
                guiGraphics.drawString(font, "$trimmed$ellipsis", DESCRIPTION_X, y, COLOR_MUTED, false)
            } else {
                guiGraphics.drawString(font, line, DESCRIPTION_X, y, COLOR_MUTED, false)
            }
        }
    }

    private fun wrapText(text: String, maxWidth: Int): List<String> {
        if (text.isBlank()) {
            return emptyList()
        }

        val lines = mutableListOf<String>()
        text.lines().forEach { paragraph ->
            var current = ""
            paragraph.split(' ').forEach { word ->
                val candidate = if (current.isBlank()) word else "$current $word"
                if (textWidth(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotBlank()) {
                        lines.add(current)
                    }
                    current = if (textWidth(word) <= maxWidth) word else trimToWidth(word, maxWidth)
                }
            }
            if (current.isNotBlank()) {
                lines.add(current)
            }
        }
        return lines
    }

    private fun trimToWidth(text: String, maxWidth: Int): String {
        if (maxWidth <= 0) {
            return ""
        }
        var end = text.length
        while (end > 0 && textWidth(text.substring(0, end)) > maxWidth) {
            end--
        }
        return text.substring(0, end)
    }

    private fun ellipsize(text: String, maxWidth: Int): String {
        if (textWidth(text) <= maxWidth) {
            return text
        }
        val ellipsis = "..."
        return trimToWidth(text, maxWidth - textWidth(ellipsis)) + ellipsis
    }

    private fun textWidth(text: String): Int = font.width(Component.literal(text))

    private fun renderDropScrollbar(guiGraphics: GuiGraphics, dropCount: Int, visibleRows: Int) {
        val x = DROP_AREA_X + DROP_AREA_WIDTH + 1
        val y = DROP_AREA_Y
        guiGraphics.fill(x, y, x + SCROLLBAR_WIDTH, y + DROP_AREA_HEIGHT, 0xFF8B8B8B.toInt())
        val maxScroll = max(0, dropCount - visibleRows)
        val thumbHeight = if (dropCount <= visibleRows) {
            DROP_AREA_HEIGHT
        } else {
            max(10, DROP_AREA_HEIGHT * visibleRows / dropCount)
        }
        val thumbTravel = DROP_AREA_HEIGHT - thumbHeight
        val thumbY = y + if (maxScroll == 0) 0 else thumbTravel * dropScrollOffset / maxScroll
        guiGraphics.fill(x + 1, thumbY, x + SCROLLBAR_WIDTH - 1, thumbY + thumbHeight, 0xFFE0E0E0.toInt())
        guiGraphics.hLine(x + 1, x + SCROLLBAR_WIDTH - 2, thumbY, COLOR_VANILLA_LIGHT)
        guiGraphics.vLine(x + 1, thumbY, thumbY + thumbHeight - 1, COLOR_VANILLA_LIGHT)
        guiGraphics.hLine(x + 1, x + SCROLLBAR_WIDTH - 2, thumbY + thumbHeight - 1, COLOR_VANILLA_DARK)
        guiGraphics.vLine(x + SCROLLBAR_WIDTH - 2, thumbY, thumbY + thumbHeight - 1, COLOR_VANILLA_DARK)
    }

    private fun renderInset(guiGraphics: GuiGraphics, x: Int, y: Int, width: Int, height: Int) {
        guiGraphics.fill(x, y, x + width, y + height, 0xFF8B8B8B.toInt())
        guiGraphics.hLine(x, x + width - 1, y, COLOR_VANILLA_DARK)
        guiGraphics.vLine(x, y, y + height - 1, COLOR_VANILLA_DARK)
        guiGraphics.hLine(x, x + width - 1, y + height - 1, COLOR_VANILLA_LIGHT)
        guiGraphics.vLine(x + width - 1, y, y + height - 1, COLOR_VANILLA_LIGHT)
    }

    private fun syncDropScroll() {
        val snapshot = menu.currentSnapshot()
        val detailId = snapshot.detail?.lootboxId.orEmpty()
        if (snapshot.version != lastSnapshotVersion || detailId != lastDetailId) {
            if (detailId != lastDetailId || snapshot.view != CasinoView.DETAIL) {
                dropScrollOffset = 0
            }
            lastSnapshotVersion = snapshot.version
            lastDetailId = detailId
        }
        dropScrollOffset = dropScrollOffset.coerceIn(0, maxDropScroll())
    }

    private fun maxDropScroll(): Int {
        val visibleRows = DROP_AREA_HEIGHT / DROP_ROW_HEIGHT
        val drops = menu.currentSnapshot().detail?.drops?.size ?: 0
        return max(0, drops - visibleRows)
    }

    private fun syncPageSize() {
        val snapshot = menu.currentSnapshot()
        val targetWidth = when {
            isEmptyLootboxPage(snapshot) -> EMPTY_IMAGE_WIDTH
            snapshot.view == CasinoView.LIST -> LIST_IMAGE_WIDTH
            else -> DETAIL_IMAGE_WIDTH
        }
        val targetHeight = when {
            isEmptyLootboxPage(snapshot) -> EMPTY_IMAGE_HEIGHT
            snapshot.view == CasinoView.LIST -> LIST_IMAGE_HEIGHT
            else -> DETAIL_IMAGE_HEIGHT
        }
        if (imageWidth != targetWidth || imageHeight != targetHeight) {
            imageWidth = targetWidth
            imageHeight = targetHeight
            leftPos = (width - imageWidth) / 2
            topPos = (height - imageHeight) / 2
        }
    }

    private fun isEmptyLootboxPage(snapshot: ru.lavafrai.svogame.score.shop.CasinoSnapshot = menu.currentSnapshot()): Boolean {
        return snapshot.view == CasinoView.LIST && !snapshot.loading && snapshot.totalEntries == 0
    }

    private fun renderEmptyListPage(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        renderPageBackground(guiGraphics, imageHeight)

        val title = Component.translatable("gui.svoshop.casino.empty.title")
        guiGraphics.drawString(font, title, leftPos + (imageWidth - font.width(title)) / 2, topPos + 16, COLOR_DEFAULT, false)

        drawCenteredWrapped(
            guiGraphics,
            Component.translatable("gui.svoshop.casino.empty.body"),
            topPos + 38,
            EMPTY_TEXT_WIDTH,
            COLOR_MUTED,
        )
        val supportBottom = drawCenteredWrapped(
            guiGraphics,
            Component.translatable("gui.svoshop.casino.empty.support"),
            topPos + 58,
            EMPTY_TEXT_WIDTH,
            COLOR_MUTED,
        )

        val website = Component.translatable("gui.svoshop.casino.empty.website").withStyle(emptyWebsiteStyle())
        val websiteX = leftPos + (imageWidth - font.width(website)) / 2
        val websiteY = supportBottom + 8
        val hovered = isEmptyWebsiteHovered(mouseX.toDouble(), mouseY.toDouble())
        guiGraphics.drawString(font, website, websiteX, websiteY, if (hovered) COLOR_HOVERED else 0xFF2468D8.toInt(), false)
    }

    private fun drawCenteredWrapped(guiGraphics: GuiGraphics, text: Component, y: Int, maxWidth: Int, color: Int): Int {
        val lines = wrapText(text.string, maxWidth)
        lines.forEachIndexed { index, line ->
            val x = leftPos + (imageWidth - textWidth(line)) / 2
            guiGraphics.drawString(font, line, x, y + index * font.lineHeight, color, false)
        }
        return y + lines.size * font.lineHeight
    }

    private fun emptyWebsiteStyle(): Style {
        return Style.EMPTY
            .withUnderlined(true)
            .withClickEvent(ClickEvent(ClickEvent.Action.OPEN_URL, EMPTY_WEBSITE_URL))
    }

    private fun isEmptyWebsiteHovered(mouseX: Double, mouseY: Double): Boolean {
        if (!isEmptyLootboxPage()) {
            return false
        }
        val website = Component.translatable("gui.svoshop.casino.empty.website")
        val websiteWidth = font.width(website)
        val websiteX = leftPos + (imageWidth - websiteWidth) / 2
        val websiteY = topPos + 58 + wrapText(Component.translatable("gui.svoshop.casino.empty.support").string, EMPTY_TEXT_WIDTH).size * font.lineHeight + 8
        return mouseX >= websiteX &&
            mouseX <= websiteX + websiteWidth &&
            mouseY >= websiteY &&
            mouseY <= websiteY + font.lineHeight
    }

    private fun renderLoadingState(guiGraphics: GuiGraphics) {
        if (!menu.currentSnapshot().loading) {
            return
        }

        val loadingText = Component.translatable("gui.svoshop.casino.loading")
        guiGraphics.drawString(font, loadingText, (width - font.width(loadingText)) / 2, topPos + 92, 0x808080, false)
    }
}
