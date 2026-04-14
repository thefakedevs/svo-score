package ru.lavafrai.svogame.score.gui

import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

object RewardAnnouncer {
    fun findServerPlayerByUuid(level: ServerLevel, uuid: UUID): ServerPlayer? {
        return level.server.playerList.players.find { it.uuid == uuid }
    }

    fun announceFragReward(player: ServerPlayer, reward: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.frag_reward", reward))
    }

    fun announceFragFinishReward(player: ServerPlayer, reward: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.frag_finish_reward", reward))
    }

    fun announceAssistReward(player: ServerPlayer, reward: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.assist_reward", reward))
    }

    fun announceTeamkillPenalty(player: ServerPlayer, penalty: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.teamkill_penalty", penalty))
    }

    fun announceVehicleFragReward(player: ServerPlayer, reward: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.vehicle_frag_reward", reward))
    }

    fun announceVehicleTeamkillPenalty(player: ServerPlayer, penalty: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.vehicle_teamkill_penalty", penalty))
    }

    fun announceSuicide(player: ServerPlayer, penalty: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.suicide", penalty))
    }

    fun announceStartBonus(player: ServerPlayer, bonus: Int) {
        player.sendSystemMessage(Component.translatable("message.svoshop.start_bonus", bonus))
    }
}
