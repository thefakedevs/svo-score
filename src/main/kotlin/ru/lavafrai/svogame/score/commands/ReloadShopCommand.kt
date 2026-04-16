package ru.lavafrai.svogame.score.commands

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.context.CommandContext
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.shop.S3KitStorageService
import ru.lavafrai.svogame.score.shop.SvoShopSessionService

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
        S3KitStorageService.initialize()
        val error = ShopConfigManager.reload()
        if (error != null) {
            context.source.sendFailure(
                Component.literal("Failed to reload SvoShop config: $error").withStyle(ChatFormatting.RED)
            )
            return 0
        }

        SvoShopSessionService.refreshAll(context.source.server.playerList.players).forEach { (player, snapshot) ->
            SvoShopNetwork.sendToPlayer(player, SvoShopSnapshotPacket(snapshot))
        }

        context.source.sendSuccess(
            { Component.literal("SvoShop configuration reloaded successfully").withStyle(ChatFormatting.GREEN) },
            true
        )
        return 1
    }
}
