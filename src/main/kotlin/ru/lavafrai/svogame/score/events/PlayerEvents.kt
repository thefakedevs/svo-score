package ru.lavafrai.svogame.score.events

import net.minecraftforge.event.entity.player.PlayerEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.shop.SvoShopSessionService

@Mod.EventBusSubscriber(modid = SvoShopMod.MODID)
object PlayerEvents {
    @SubscribeEvent
    fun onPlayerLoggedOut(event: PlayerEvent.PlayerLoggedOutEvent) {
        SvoShopSessionService.close(event.entity.uuid)
    }
}
