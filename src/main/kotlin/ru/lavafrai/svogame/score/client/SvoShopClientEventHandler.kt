package ru.lavafrai.svogame.score.client

import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.ClientPlayerNetworkEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.SvoShopClientState

@Mod.EventBusSubscriber(modid = SvoShopMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = [Dist.CLIENT])
object SvoShopClientEventHandler {
    @SubscribeEvent
    fun onClientLogin(event: ClientPlayerNetworkEvent.LoggingIn) {
        SvoShopClientState.resetServerState()
    }

    @SubscribeEvent
    fun onClientLogout(event: ClientPlayerNetworkEvent.LoggingOut) {
        SvoShopClientState.resetServerState()
    }
}
