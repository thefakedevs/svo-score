package ru.lavafrai.svogame.score.commands

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.context.CommandContext
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.network.PacketDistributor
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.network.ScoreNetwork
import ru.lavafrai.svogame.score.network.packets.ShopContentPacket

object ReloadShopCommand {
    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("svoshop")
                .then(
                    Commands.literal("reload")
                        .requires { it.hasPermission(2) }
                        .executes(::reloadConfig)
                )
        )
    }

    private fun reloadConfig(context: CommandContext<CommandSourceStack>): Int {
        val source = context.source
        
        // Перезагружаем конфиг
        val error = ShopConfigManager.reload()
        
        if (error != null) {
            // Произошла ошибка - выводим в чат и продолжаем работу со старым конфигом
            source.sendFailure(
                Component.literal("Failed to reload shop config: $error")
                    .withStyle(ChatFormatting.RED)
            )
            source.sendSuccess(
                { Component.literal("Continuing with old configuration").withStyle(ChatFormatting.YELLOW) },
                false
            )
            return 0
        }
        
        // Успешно перезагрузили - отправляем обновленный конфиг всем игрокам
        val server = source.server
        val newTabs = ShopConfigManager.getTabs()
        
        server.playerList.players.forEach { player ->
            ScoreNetwork.CHANNEL.send(
                PacketDistributor.PLAYER.with { player },
                ShopContentPacket(newTabs)
            )
        }
        
        source.sendSuccess(
            { Component.literal("Shop configuration reloaded successfully!").withStyle(ChatFormatting.GREEN) },
            true
        )
        
        return 1
    }
}
