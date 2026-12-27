package ru.lavafrai.svogame.score.gui

import net.minecraft.network.chat.Component
import ru.lavafrai.svogame.score.misc.SvoShopFormatter
import net.minecraft.server.level.ServerPlayer

object RewardAnnouncer {
    fun announce(player: ServerPlayer, reason: String, reward: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.$reason", SvoShopFormatter.money(reward.toLong())))
    }
}
