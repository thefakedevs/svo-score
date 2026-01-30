package ru.lavafrai.svogame.score.gui

import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer

object RewardAnnouncer {
    fun announceFragReward(player: ServerPlayer, reward: Int) {
        player.sendSystemMessage(
            Component.translatable("message.score.frag_reward", reward)
        )
    }

    fun announceTeamkillPenalty(player: ServerPlayer, penalty: Int) {
        player.sendSystemMessage(
            Component.translatable("message.score.teamkill_penalty", penalty)
        )
    }

    fun announceVehicleFragReward(player: ServerPlayer, reward: Int) {
        player.sendSystemMessage(
            Component.translatable("message.score.vehicle_frag_reward", reward)
        )
    }

    fun announceVehicleTeamkillPenalty(player: ServerPlayer, penalty: Int) {
        player.sendSystemMessage(
            Component.translatable("message.score.vehicle_teamkill_penalty", penalty)
        )
    }

    fun announceSuicide(player: ServerPlayer, penalty: Int) {
        player.sendSystemMessage(
            Component.translatable("message.score.suicide", penalty)
        )
    }

    fun announceStartBonus(player: ServerPlayer, bonus: Int) {
        player.sendSystemMessage(
            Component.translatable("message.score.start_bonus", bonus)
        )
    }
}