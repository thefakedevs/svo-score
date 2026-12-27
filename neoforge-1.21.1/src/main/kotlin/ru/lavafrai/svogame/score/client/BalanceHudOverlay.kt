package ru.lavafrai.svogame.score.client

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.neoforged.neoforge.client.event.RenderGuiEvent
import net.neoforged.bus.api.SubscribeEvent
import ru.lavafrai.svogame.gameMod.common.client.SvoHudVisibility
import ru.lavafrai.svogame.gameMod.trigger.client.TriggerHud
import ru.lavafrai.svogame.score.gui.SvoShopClientState

import net.minecraft.world.entity.HumanoidArm

object BalanceHudOverlay {
    private const val HOTBAR_WIDTH = 182
    private const val HEIGHT = 22

    // SBW can suppress the vanilla hotbar entirely while its own instruments remain visible.
    @SubscribeEvent
    fun render(event: RenderGuiEvent.Post) {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        if (mc.options.hideGui || player.isSpectator || mc.screen != null ||
            !SvoShopClientState.balanceHudVisible || TriggerHud.active || SvoHudVisibility.instruments(mc)) return
        val text = SvoShopClientState.balanceText ?: return
        val gui = event.guiGraphics
        val font = mc.font
        val width = maxOf(font.width(text) + 14, 44)
        val offhand = player.mainArm == HumanoidArm.LEFT && !player.offhandItem.isEmpty
        val afterHotbar = gui.guiWidth() / 2 + HOTBAR_WIDTH / 2 + 4 + if (offhand) 29 else 0
        // SBW reserves the lower right for weapons and vehicle controls.
        val reserve = if (SvoHudVisibility.hasWeaponInstruments(player)) 132 else 4
        val fits = !player.isPassenger && afterHotbar + width <= gui.guiWidth() - reserve
        val edge = if (player.isPassenger) maxOf(7, gui.guiWidth() * 6 / 100) else 7
        val x = if (fits) afterHotbar else gui.guiWidth() - width - edge
        val y = if (fits) gui.guiHeight() - HEIGHT else if (player.isPassenger) maxOf(29, gui.guiHeight() * 9 / 100) else 54
        panel(gui, x, y, width)
        val color = if (text.startsWith("-")) 0xFFFF8779.toInt() else 0xFFA3E3AB.toInt()
        gui.drawString(font, text, x + (width - font.width(text)) / 2, y + 7, color, false)
    }

    // The vanilla offhand sprite has transparent padding that also stretches with the amount.
    private fun panel(gui: GuiGraphics, x: Int, y: Int, width: Int) {
        gui.fill(x + 1, y, x + width - 1, y + HEIGHT, 0xD4080A0B.toInt())
        gui.fill(x, y + 1, x + width, y + HEIGHT - 1, 0xAE070A0B.toInt())
        gui.fill(x + 1, y + 1, x + width - 1, y + HEIGHT - 1, 0xFF727675.toInt())
        gui.fill(x + 2, y + 2, x + width - 2, y + HEIGHT - 2, 0xFF232927.toInt())
        gui.fill(x + 3, y + 3, x + width - 3, y + HEIGHT - 3, 0xFF303634.toInt())
    }
}
