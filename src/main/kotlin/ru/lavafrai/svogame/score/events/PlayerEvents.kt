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
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerRespawnEvent

@Mod.EventBusSubscriber(modid = SvoScoreMod.MODID)
object PlayerEvents {
    @SubscribeEvent
    fun onPlayerLoggedIn(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity
        if (player is ServerPlayer) {
            syncShopContent(player)
        }
    }

    /**
     * Отправляет актуальный контент магазина игроку.
     *
     * ВАЖНО: Смена команды игрока не отслеживается напрямую через события Forge.
     * Вместо этого контент синхронизируется при открытии магазина (см. SvoShopBlock.use()).
     * Это гарантирует, что игрок всегда видит актуальные вкладки.
     */
    private fun syncShopContent(player: ServerPlayer) {
        ScoreNetwork.CHANNEL.send(
            PacketDistributor.PLAYER.with { player },
            ShopContentPacket(ShopConfigManager.getFilteredTabs(player))
        )
    }
}

