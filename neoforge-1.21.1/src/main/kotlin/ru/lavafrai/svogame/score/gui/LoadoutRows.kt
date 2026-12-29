package ru.lavafrai.svogame.score.gui

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import org.joml.Vector2i
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Items
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.loadout.LoadoutAction
import ru.lavafrai.svogame.score.loadout.LoadoutOffer
import ru.lavafrai.svogame.score.loadout.LoadoutStatus
import ru.lavafrai.svogame.score.loadout.LoadoutView
import ru.lavafrai.svogame.score.misc.SvoShopFormatter

internal val SHOP_TEXTURE = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png")
internal fun loadoutText(key: String, vararg args: Any) = Component.translatable("gui.svoshop.loadout.$key", *args)

internal fun shopHeader(graphics: GuiGraphics, font: Font, title: Component, x: Int, y: Int) {
    val balance = SvoShopClientState.latestBalance ?: 0
    val money = SvoShopClientState.balanceText ?: "…"
    val full = Component.translatable("gui.svoshop.shop.balance", money)
    val amount = if (font.width(title) + font.width(full) <= 158) full else Component.literal(money)
    val right = x + 170 - font.width(amount)
    val caption = font.substrByWidth(title, maxOf(0, right - x - 12))
    graphics.drawString(font, Language.getInstance().getVisualOrder(caption), x + 8, y + 6, 0x404040, false)
    graphics.drawString(font, amount, right, y + 6, if (balance < 0) 0x921B1B else 0x174E31, false)
}

/** The first two 18-pixel rows are shared by the shop tab and the respawn screen. */
internal class LoadoutRows(
    private val left: Int,
    private val top: Int,
    private val shop: Boolean,
    register: (Button) -> Unit,
    private val submit: (LoadoutView, LoadoutAction) -> Unit,
) {
    private var view: LoadoutView? = null
    private var confirming = false
    private var busy = false
    private var enabled = true
    private var confirmAfter = 0L
    private val balance get() = SvoShopClientState.latestBalance ?: 0
    private val book = Items.WRITABLE_BOOK.defaultInstance
    private val rows = listOf(
        Row(0, "saved", LoadoutAction.BUY_SAVED),
        Row(1, "last", LoadoutAction.BUY_LAST),
        Row(2, "save", LoadoutAction.SAVE),
    ).take(if (shop) 3 else 2)
    private val replace = Button.builder(loadoutText("replace")) { send(LoadoutAction.REPLACE) }
        .bounds(left + 8, top + 50, 79, 20).build()
    private val cancel = Button.builder(Component.translatable("gui.cancel")) { confirming = false }
        .bounds(left + 89, top + 50, 79, 20).build()

    init {
        rows.forEach(register)
        if (shop) {
            register(replace)
            register(cancel)
        }
        update(null, false)
    }

    private fun send(action: LoadoutAction) {
        val current = view ?: return
        if (!enabled || busy) return
        if (action == LoadoutAction.SAVE && current.hasSaved) {
            confirming = true
            confirmAfter = net.minecraft.Util.getMillis() + 250L
            return
        }
        busy = true
        confirming = false
        submit(current, action)
    }

    fun update(next: LoadoutView?, allow: Boolean) {
        if (view?.token != next?.token) {
            confirming = false
            busy = false
        }
        view = next
        enabled = allow
        for (row in rows) {
            row.visible = next != null && !confirming
            row.active = row.visible && allow && !busy && row.canUse()
        }
        replace.visible = confirming
        cancel.visible = confirming
        replace.active = allow && !busy && net.minecraft.Util.getMillis() >= confirmAfter
    }

    fun cancelConfirmation(): Boolean {
        if (!confirming) return false
        confirming = false
        return true
    }

    fun renderDetails(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
        val current = view ?: return
        if (confirming) {
            val prompt = loadoutText("confirm")
            graphics.drawString(font, prompt, left + 88 - font.width(prompt) / 2, top + 19, 0x303030, false)
            fun line(y: Int, label: String, offer: LoadoutOffer) {
                val price = SvoShopFormatter.money(offer.price.toLong())
                val text = loadoutText(label)
                if (offer.weapon.isNotEmpty()) text.append(" — ").append(offer.weapon)
                val right = left + 166 - font.width(price)
                graphics.drawString(font, Language.getInstance().getVisualOrder(font.substrByWidth(text, right - left - 12)),
                    left + 10, top + y, 0x404040, false)
                graphics.drawString(font, price, right, top + y, 0x174E31, false)
            }
            line(30, "before", current.saved)
            line(40, "after", current.current)
            return
        }
        val row = rows.firstOrNull { it.visible && it.contains(mouseX, mouseY) }
            ?: rows.firstOrNull { it.visible && it.isFocused && Minecraft.getInstance().lastInputType.isKeyboard } ?: return
        val offer = row.offer() ?: return
        val lines = mutableListOf<Component>(row.message.copy().withStyle(ChatFormatting.GOLD))
        offer.highlights.forEachIndexed { index, text ->
            lines += text.copy().withStyle(if (index == 0 && offer.weapon.isNotEmpty()) ChatFormatting.WHITE else ChatFormatting.GRAY)
        }
        if (offer.other > 0) {
            val form = when {
                offer.other % 100 in 11..14 -> "many"
                offer.other % 10 == 1 -> "one"
                offer.other % 10 in 2..4 -> "few"
                else -> "many"
            }
            lines += loadoutText("other.$form", offer.other).withStyle(ChatFormatting.GRAY)
        }
        if (offer.status != LoadoutStatus.READY) {
            val hint = when (offer.status) {
                LoadoutStatus.EMPTY -> if (row.saves) "no_current" else if (row.index == 0) "no_saved" else "no_last"
                LoadoutStatus.DUPLICATE -> if (row.saves) "already_saved" else "same"
                LoadoutStatus.MISSING -> "missing"
                LoadoutStatus.CLAIMED -> "claimed"
                LoadoutStatus.TOO_LARGE -> "too_large"
            }
            lines += loadoutText(hint).withStyle(ChatFormatting.YELLOW)
        } else {
            lines += Component.empty()
            val price = offer.price.toLong()
            val enough = offer.affordable(balance)
            lines += Component.translatable("gui.svoshop.shop.price", SvoShopFormatter.money(price))
                .withStyle(if (enough || row.saves) ChatFormatting.GREEN else ChatFormatting.RED)
            if (row.saves) {
                lines += if (offer.skipped) loadoutText("skipped").withStyle(ChatFormatting.YELLOW)
                    else loadoutText("save_hint").withStyle(ChatFormatting.GRAY)
            } else if (enough) {
                lines += loadoutText("left", SvoShopFormatter.money(balance - price)).withStyle(ChatFormatting.GRAY)
            } else {
                lines += loadoutText("short", SvoShopFormatter.money(price - balance)).withStyle(ChatFormatting.RED)
            }
        }
        // Anchor to the row rather than the cursor so the price and the other choice stay visible.
        // At high GUI scales fit the tooltip under the choices instead of covering both buttons.
        val anchor = ClientTooltipPositioner { sw, sh, _, _, w, h ->
            val edge = left + if (shop) 213 else 185
            when {
                edge + w + 6 <= sw -> Vector2i(edge, row.y.coerceAtMost(sh - h - 6))
                left >= w + 15 -> Vector2i(left - w - 9, row.y.coerceAtMost(sh - h - 6))
                else -> Vector2i((sw - w) / 2, minOf(top + (if (shop) 78 else 60), sh - h - 6))
            }
        }
        val text = lines.flatMap {
            if (it.string.isEmpty()) listOf(it.visualOrderText) else font.split(it, graphics.guiWidth() - 24)
        }
        graphics.renderTooltip(font, text, anchor, mouseX, mouseY)
    }

    private inner class Row(val index: Int, label: String, action: LoadoutAction) :
        Button(builder(loadoutText(label)) { send(action) }.bounds(left + 25, top + 17 + 18 * index, 144, 18)) {
        val saves = action == LoadoutAction.SAVE
        private val sprite = if (saves) null else ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "loadout/$label")
        fun offer() = when (index) {
            0 -> view?.saved
            1 -> view?.last
            else -> view?.current
        }
        fun canUse(): Boolean {
            val offer = offer() ?: return false
            return if (saves) offer.status == LoadoutStatus.READY else offer.available(balance)
        }
        fun contains(mx: Int, my: Int) = mx in (x - 18) until (x + width) && my in y until (y + height)

        override fun renderWidget(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partial: Float) {
            if (sprite != null) graphics.blitSprite(sprite, x - 17, y + 1, 16, 16)
            else graphics.renderItem(book, x - 17, y + 1)
            super.renderWidget(graphics, mouseX, mouseY, partial)
        }

        override fun renderString(graphics: GuiGraphics, font: Font, color: Int) {
            val data = offer() ?: return
            val showPrice = !saves && data.status == LoadoutStatus.READY
            val right = when {
                saves -> ""
                showPrice -> SvoShopFormatter.money(data.price.toLong())
                data.status == LoadoutStatus.EMPTY -> "—"
                data.status == LoadoutStatus.DUPLICATE -> loadoutText("same_short").string
                data.status == LoadoutStatus.CLAIMED -> loadoutText("taken").string
                else -> loadoutText("locked").string
            }
            val rx = x + width - 6 - font.width(right)
            val ty = y + (height - font.lineHeight) / 2 + 1
            val caption = if (font.width(message) <= rx - x - 10) message else
                if (saves) loadoutText("save_short") else loadoutText(if (index == 0) "saved_short" else "last_short")
            graphics.drawString(font, Language.getInstance().getVisualOrder(font.substrByWidth(caption, rx - x - 8)),
                x + 6, ty, color)
            val tint = when {
                !showPrice -> 0xB0B0B0
                !data.affordable(balance) -> 0xFF7777
                else -> 0xAAFFAA
            }
            graphics.drawString(font, right, rx, ty, tint)
        }
    }
}
