package ru.lavafrai.svogame.score.events

import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.event.entity.player.PlayerEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.network.PacketDistributor
import ru.lavafrai.svogame.score.SvoScoreMod
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.network.ScoreNetwork
import ru.lavafrai.svogame.score.network.packets.ShopContentPacket

@Mod.EventBusSubscriber(modid = SvoScoreMod.MODID)
object PlayerEvents {
    @SubscribeEvent
    fun onPlayerLoggedIn(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity
        if (player is ServerPlayer) {
            ScoreNetwork.CHANNEL.send(
                PacketDistributor.PLAYER.with { player },
                ShopContentPacket(ShopConfigManager.getFilteredTabs(player))
            )
        }
    }
}

