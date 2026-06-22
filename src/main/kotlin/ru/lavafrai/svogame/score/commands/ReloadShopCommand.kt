package ru.lavafrai.svogame.score.commands

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.context.CommandContext
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component
import ru.lavafrai.svogame.score.economy.ShopConfig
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
                        .executes { context -> reloadConfig(context, null) }
                        .then(
                            Commands.argument("mode", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests { context, builder ->
                                    net.minecraft.commands.SharedSuggestionProvider.suggest(listOf("world", "global", "local"), builder)
                                }
                                .executes { context ->
                                    val mode = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "mode")
                                    reloadConfig(context, mode)
                                }
                        )
                )
                .then(
                    Commands.literal("worldconfig")
                        .requires { it.hasPermission(2) }
                        .then(
                            Commands.argument("action", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests { context, builder ->
                                    net.minecraft.commands.SharedSuggestionProvider.suggest(listOf("copy", "empty"), builder)
                                }
                                .executes { context ->
                                    val action = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "action")
                                    createWorldConfig(context, action)
                                }
                        )
                )
        )
    }

    private fun reloadConfig(context: CommandContext<CommandSourceStack>, sourceMode: String?): Int {
        try {
            net.minecraftforge.fml.config.ConfigTracker.INSTANCE.loadConfigs(
                net.minecraftforge.fml.config.ModConfig.Type.COMMON,
                net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get()
            )
        } catch (error: Exception) {
            context.source.sendFailure(
                Component.literal("Failed to reload Forge config: ${error.message}").withStyle(ChatFormatting.RED)
            )
            return 0
        }

        S3KitStorageService.initialize()
        val error = ShopConfigManager.reload(context.source.server, sourceMode)
        if (error != null) {
            context.source.sendFailure(
                Component.translatable("message.svoshop.reload.failed", error).withStyle(ChatFormatting.RED)
            )
            return 0
        }

        SvoShopSessionService.refreshAllAsync(context.source.server.playerList.players) { player, snapshot ->
            SvoShopNetwork.sendToPlayer(player, SvoShopSnapshotPacket(snapshot))
        }

        context.source.sendSuccess(
            { Component.translatable("message.svoshop.reload.success").withStyle(ChatFormatting.GREEN) },
            true
        )
        return 1
    }

    private fun createWorldConfig(context: CommandContext<CommandSourceStack>, action: String): Int {
        val server = context.source.server
        val worldDir = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
        val worldFile = worldDir.resolve("svoshop.json").toFile()

        if (worldFile.exists()) {
            context.source.sendFailure(
                Component.literal("World config already exists at ${worldFile.absolutePath}").withStyle(ChatFormatting.RED)
            )
            return 0
        }

        try {
            when (action.lowercase()) {
                "copy" -> {
                    val globalFile = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("svoshop.json").toFile()
                    if (globalFile.exists()) {
                        worldFile.writeText(globalFile.readText())
                        context.source.sendSuccess(
                            { Component.literal("Successfully copied global config to world config: ${worldFile.absolutePath}").withStyle(ChatFormatting.GREEN) },
                            true
                        )
                    } else {
                        val emptyConfig = ShopConfig(listOf(), listOf())
                        val json = com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(emptyConfig)
                        worldFile.writeText(json)
                        context.source.sendSuccess(
                            { Component.literal("Global config not found. Created empty world config: ${worldFile.absolutePath}").withStyle(ChatFormatting.GREEN) },
                            true
                        )
                    }
                }
                "empty" -> {
                    val emptyConfig = ShopConfig(listOf(), listOf())
                    val json = com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(emptyConfig)
                    worldFile.writeText(json)
                    context.source.sendSuccess(
                        { Component.literal("Created empty world config: ${worldFile.absolutePath}").withStyle(ChatFormatting.GREEN) },
                        true
                    )
                }
                else -> {
                    context.source.sendFailure(
                        Component.literal("Unknown action: $action. Use 'copy' or 'empty'.").withStyle(ChatFormatting.RED)
                    )
                    return 0
                }
            }
        } catch (error: Exception) {
            context.source.sendFailure(
                Component.literal("Failed to create world config: ${error.message}").withStyle(ChatFormatting.RED)
            )
            return 0
        }

        return 1
    }
}
