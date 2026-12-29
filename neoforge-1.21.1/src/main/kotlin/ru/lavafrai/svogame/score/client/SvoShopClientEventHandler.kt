package ru.lavafrai.svogame.score.client

import net.minecraft.client.Minecraft
import net.minecraft.client.OptionInstance
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.DeathScreen
import net.minecraft.client.gui.screens.ReceivingLevelScreen
import net.minecraft.client.gui.screens.options.OptionsScreen
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.ScreenEvent
import net.neoforged.bus.api.SubscribeEvent
import ru.lavafrai.svogame.score.config.SvoShopClientConfig
import ru.lavafrai.svogame.score.gui.RespawnLoadoutScreen
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import ru.lavafrai.svogame.score.loadout.LoadoutAction
import ru.lavafrai.svogame.score.loadout.LoadoutView
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.LoadoutActionPacket
import java.lang.ref.WeakReference

object SvoShopClientEventHandler {
    private var offer: LoadoutView? = null
    private var delay = 0
    private var option = WeakReference<AbstractWidget>(null)

    fun onOffer(view: LoadoutView, balance: Int) {
        offer = null
        SvoShopClientState.latestBalance = balance
        if (!SvoShopClientConfig.showOnRespawn.get()) {
            SvoShopNetwork.sendToServer(LoadoutActionPacket(view.token, LoadoutAction.DISMISS))
            return
        }
        offer = view
        delay = 0
    }

    @SubscribeEvent
    fun tick(event: ClientTickEvent.Post) {
        val view = offer ?: return
        val mc = Minecraft.getInstance()
        val player = mc.player
        // A position sync and the level loading screen can arrive in the same tick as the offer.
        if (++delay < 100 && (mc.screen is DeathScreen || mc.screen is ReceivingLevelScreen ||
                mc.overlay != null || player == null || !player.isAlive)) return
        offer = null
        if (mc.screen == null && mc.overlay == null && player != null && player.isAlive &&
            !player.isSpectator && player.containerMenu === player.inventoryMenu && SvoShopClientConfig.showOnRespawn.get()) {
            mc.setScreen(RespawnLoadoutScreen(view))
        } else if (mc.connection != null) {
            SvoShopNetwork.sendToServer(LoadoutActionPacket(view.token, LoadoutAction.DISMISS))
        }
    }

    @SubscribeEvent
    fun initOptions(event: ScreenEvent.Init.Post) {
        val screen = event.screen as? OptionsScreen ?: return
        val done = event.listenersList.filterIsInstance<Button>().firstOrNull { it.message == CommonComponents.GUI_DONE } ?: return
        val setting = OptionInstance.createBoolean("options.svoshop.respawn",
            OptionInstance.cachedConstantTooltip(Component.translatable("options.svoshop.respawn.tooltip")),
            SvoShopClientConfig.showOnRespawn.get(), SvoShopClientConfig::setVisible)
        val toggle = setting.createButton(Minecraft.getInstance().options, screen.width / 2 - 154, done.y, 150)
        option = WeakReference(toggle)
        done.width = 150
        done.x = screen.width / 2 + 4
        event.addListener(toggle)
    }

    @SubscribeEvent
    fun alignFooter(event: ScreenEvent.Render.Pre) {
        val screen = event.screen as? OptionsScreen ?: return
        // Vanilla reflows the footer on GUI scale changes without re-running init().
        val toggle = option.get()?.takeIf { it in screen.children() } ?: return
        val done = screen.children().firstOrNull { it is Button && it.message == CommonComponents.GUI_DONE } as? Button ?: return
        toggle.setPosition(screen.width / 2 - 154, done.y)
        done.x = screen.width / 2 + 4
    }

    @SubscribeEvent
    fun onClientLogin(event: ClientPlayerNetworkEvent.LoggingIn) {
        offer = null
        SvoShopClientState.resetServerState()
    }

    @SubscribeEvent
    fun onClientLogout(event: ClientPlayerNetworkEvent.LoggingOut) {
        offer = null
        SvoShopClientState.resetServerState()
    }
}
