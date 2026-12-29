package ru.lavafrai.svogame.score.gui

import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Checkbox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import ru.lavafrai.svogame.score.config.SvoShopClientConfig
import ru.lavafrai.svogame.score.loadout.LoadoutAction
import ru.lavafrai.svogame.score.loadout.LoadoutService
import ru.lavafrai.svogame.score.loadout.LoadoutView
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.LoadoutActionPacket

class RespawnLoadoutScreen(private val view: LoadoutView) : Screen(loadoutText("title")) {
    private lateinit var rows: LoadoutRows
    private var submitted = false
    private var ticks = 0
    private val left get() = (width - 176) / 2
    private val top get() = (height - 109) / 2

    override fun init() {
        rows = LoadoutRows(left, top, false, { addRenderableWidget(it) }) { quote, action ->
            if (!submitted) {
                submitted = true
                SvoShopNetwork.sendToServer(LoadoutActionPacket(quote.token, action))
                onClose()
            }
        }
        rows.update(view, true)
        // Chest labels use unshadowed dark text. Keep the entire label clickable and narrated.
        val label = loadoutText("hide")
        addRenderableWidget(Checkbox.builder(Component.empty(), font)
            .pos(left + 8, top + 58).maxWidth(160)
            .selected(!SvoShopClientConfig.showOnRespawn.get())
            .onValueChange { _, value -> SvoShopClientConfig.setVisible(!value) }.build().apply {
                message = label
                width = 160
            })
        addRenderableWidget(Button.builder(loadoutText("skip")) { onClose() }
            .bounds(left + 7, top + 81, 162, 20).build())
    }

    override fun renderBackground(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partial: Float) {
        super.renderBackground(graphics, mouseX, mouseY, partial)
        // The shop's chest texture, with a shortened body and no inventory.
        graphics.blit(SHOP_TEXTURE, left, top, 0, 0, 176, 17)
        for (i in 0 until 8) graphics.blit(SHOP_TEXTURE, left, top + 17 + 10 * i, 0, 127, 176, 10)
        graphics.blit(SHOP_TEXTURE, left, top + 97, 0, 127, 176, 5)
        graphics.blit(SHOP_TEXTURE, left, top + 102, 0, 215, 176, 7)
        graphics.drawString(font, loadoutText("hide"), left + 29, top + 62, 0x404040, false)
        shopHeader(graphics, font, title, left, top)
    }

    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partial: Float) {
        rows.update(view, !submitted)
        super.render(graphics, mouseX, mouseY, partial)
        rows.renderDetails(graphics, font, mouseX, mouseY)
    }

    override fun tick() {
        val player = minecraft?.player
        if (player == null || !player.isAlive || player.isSpectator || ++ticks >= LoadoutService.OFFER_TICKS) onClose()
    }

    override fun removed() {
        if (!submitted && minecraft?.connection != null) {
            submitted = true
            SvoShopNetwork.sendToServer(LoadoutActionPacket(view.token, LoadoutAction.DISMISS))
        }
        super.removed()
    }

    override fun isPauseScreen() = false
}
