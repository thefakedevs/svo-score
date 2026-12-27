package ru.lavafrai.svogame.score.commands

import com.google.gson.GsonBuilder
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.SuggestionProvider
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.projectile.ProjectileUtil
import net.minecraft.core.registries.BuiltInRegistries
import ru.lavafrai.svogame.score.items.ShopItemData
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopProduct
import ru.lavafrai.svogame.score.economy.ShopProductConfig
import ru.lavafrai.svogame.score.shop.NetworkDispatchers
import ru.lavafrai.svogame.score.shop.S3KitStorageService
import kotlinx.coroutines.launch

object SvoCommand {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    private val categorySuggestions = SuggestionProvider<CommandSourceStack> { _, builder ->
        val categories = mutableSetOf("animals", "vehicles", "npcs", "monsters", "misc")
        ShopConfigManager.getConfiguredTabs().forEach { tab ->
            tab.products.forEach { product ->
                if (product is ShopProduct.EntityProduct) {
                    categories.addAll(product.spawnCategories)
                }
            }
        }
        SharedSuggestionProvider.suggest(categories, builder)
    }

    private val s3KitSuggestions = SuggestionProvider<CommandSourceStack> { _, builder ->
        SharedSuggestionProvider.suggest(S3KitStorageService.listKitIds(), builder)
    }

    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("svoshop")
                .then(
                    Commands.literal("s3kit")
                        .requires { it.hasPermission(2) }
                        .then(
                            Commands.literal("load")
                                .then(
                                    Commands.argument("id", StringArgumentType.word())
                                        .suggests(s3KitSuggestions)
                                        .executes(::loadS3Kit)
                                )
                        )
                        .then(
                            Commands.literal("export")
                                .then(
                                    Commands.argument("id", StringArgumentType.word())
                                        .suggests(s3KitSuggestions)
                                        .executes(::exportS3Kit)
                                )
                        )
                )
                .then(
                    Commands.literal("export")
                        .requires { it.hasPermission(2) }
                        .then(Commands.literal("item").executes(::exportItem))
                        .then(Commands.literal("entity").executes(::exportEntity))
                        .then(
                            Commands.literal("platform")
                                .then(
                                    Commands.argument("name", StringArgumentType.string())
                                        .then(
                                            Commands.argument("category", StringArgumentType.word())
                                                .suggests(categorySuggestions)
                                                .executes(::exportPlatformWithArgs)
                                        )
                                )
                                .executes(::exportPlatform)
                        )
                        .executes(::exportAuto)
                )
                .then(
                    Commands.literal("rotation")
                        .requires { it.hasPermission(2) }
                        .executes(::showRotation)
                )
        )
    }

    private fun loadS3Kit(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val id = StringArgumentType.getString(context, "id")
        if (!S3KitStorageService.isEnabled()) {
            context.source.sendFailure(Component.translatable("message.svoshop.s3kit.disabled"))
            return 0
        }

        NetworkDispatchers.scope.launch {
            val definitionResult = S3KitStorageService.loadKitDefinitionSuspending(id)
            player.server.execute {
                if (definitionResult.isFailure) {
                    context.source.sendFailure(
                        Component.translatable(
                            "message.svoshop.s3kit.load.failed",
                            definitionResult.exceptionOrNull()?.message ?: "unknown",
                        )
                    )
                    return@execute
                }

                val result = S3KitStorageService.deliverKitDefinition(player, definitionResult.getOrThrow())
                if (result.isFailure) {
                    context.source.sendFailure(
                        Component.translatable(
                            "message.svoshop.s3kit.load.failed",
                            result.exceptionOrNull()?.message ?: "unknown",
                        )
                    )
                    return@execute
                }

                val summary = result.getOrThrow()
                val message = if (summary.droppedItems > 0) {
                    Component.translatable(
                        "message.svoshop.s3kit.load.success_with_drops",
                        id,
                        summary.deliveredItems,
                        summary.droppedItems,
                    )
                } else {
                    Component.translatable("message.svoshop.s3kit.load.success", id, summary.deliveredItems)
                }
                context.source.sendSuccess({ message.withStyle(ChatFormatting.GREEN) }, true)
            }
        }
        return 1
    }

    private fun exportS3Kit(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val id = StringArgumentType.getString(context, "id")
        if (!S3KitStorageService.isEnabled()) {
            context.source.sendFailure(Component.translatable("message.svoshop.s3kit.disabled"))
            return 0
        }

        val definitionResult = S3KitStorageService.capturePlayerKitDefinition(player, id)
        if (definitionResult.isFailure) {
            context.source.sendFailure(
                Component.translatable(
                    "message.svoshop.s3kit.export.failed",
                    definitionResult.exceptionOrNull()?.message ?: "unknown",
                )
            )
            return 0
        }

        NetworkDispatchers.scope.launch {
            val result = S3KitStorageService.exportKitDefinitionSuspending(definitionResult.getOrThrow())
            player.server.execute {
                if (result.isFailure) {
                    context.source.sendFailure(
                        Component.translatable(
                            "message.svoshop.s3kit.export.failed",
                            result.exceptionOrNull()?.message ?: "unknown",
                        )
                    )
                    return@execute
                }

                val summary = result.getOrThrow()
                context.source.sendSuccess(
                    {
                        Component.translatable("message.svoshop.s3kit.export.success", id, summary.itemCount)
                            .withStyle(ChatFormatting.GREEN)
                    },
                    true
                )
            }
        }
        return 1
    }

    private fun exportItem(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val itemStack = player.mainHandItem
        if (itemStack.isEmpty) {
            context.source.sendFailure(Component.translatable("message.svoshop.export.item.no_item"))
            return 0
        }

        val itemId = BuiltInRegistries.ITEM.getKey(itemStack.item).toString()
        val grantStack = itemStack.copy()
        val config = ShopProductConfig(
            type = "item",
            item = itemId,
            count = grantStack.count,
            price = 100,
            grantNbt = ShopItemData.export(grantStack),
        )
        sendCopyableJson(context, Component.translatable("message.svoshop.export.item.success"), gson.toJson(config))
        return 1
    }

    private fun exportEntity(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val entity = getTargetEntity(player, 10.0)
        if (entity == null) {
            context.source.sendFailure(Component.translatable("message.svoshop.export.entity.no_target"))
            return 0
        }
        if (entity is ItemEntity || entity is net.minecraft.world.entity.player.Player) {
            context.source.sendFailure(Component.translatable("message.svoshop.export.entity.invalid_target"))
            return 0
        }

        val entityType = BuiltInRegistries.ENTITY_TYPE.getKey(entity.type).toString()
        val nbt = entity.saveWithoutId(net.minecraft.nbt.CompoundTag()).apply {
            remove("UUID")
            remove("Pos")
            remove("Motion")
            remove("Rotation")
        }
        val config = ShopProductConfig(
            type = "entity",
            entityType = entityType,
            displayItem = guessDisplayItem(entityType),
            spawnCategories = listOf("animals"),
            price = 500,
            grantNbt = if (nbt.isEmpty) null else nbt.toString(),
            displayLore = listOf("Exported entity"),
        )
        sendCopyableJson(context, Component.translatable("message.svoshop.export.entity.success"), gson.toJson(config))
        return 1
    }

    private fun exportAuto(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        return if (!player.mainHandItem.isEmpty) {
            exportItem(context)
        } else if (getTargetEntity(player, 10.0) != null) {
            exportEntity(context)
        } else {
            context.source.sendFailure(Component.translatable("message.svoshop.export.auto.no_target"))
            0
        }
    }

    private fun exportPlatform(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val pos = player.position()
        val json = gson.toJson(
            mapOf(
                "name" to "Platform 1",
                "category" to "animals",
                "x" to pos.x,
                "y" to pos.y,
                "z" to pos.z,
                "world" to player.level().dimension().location().toString(),
                "checkRadius" to 5.0,
                "yaw" to player.yRot,
            )
        )
        sendCopyableJson(context, Component.translatable("message.svoshop.export.platform.success"), json)
        return 1
    }

    private fun exportPlatformWithArgs(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val pos = player.position()
        val json = gson.toJson(
            mapOf(
                "name" to StringArgumentType.getString(context, "name"),
                "category" to StringArgumentType.getString(context, "category"),
                "x" to pos.x,
                "y" to pos.y,
                "z" to pos.z,
                "world" to player.level().dimension().location().toString(),
                "checkRadius" to 5.0,
                "yaw" to player.yRot,
            )
        )
        sendCopyableJson(context, Component.translatable("message.svoshop.export.platform.success"), json)
        return 1
    }

    private fun showRotation(context: CommandContext<CommandSourceStack>): Int {
        val yaw = context.source.playerOrException.yRot
        val message = Component.translatable("message.svoshop.rotation.yaw")
            .append(Component.literal(yaw.toString()).withStyle(ChatFormatting.WHITE))
            .append(Component.literal(" "))
            .append(
                Component.translatable("message.svoshop.command.copy").withStyle(ChatFormatting.GREEN).withStyle { style ->
                    style.withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, yaw.toString()))
                        .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("message.svoshop.command.copy_yaw")))
                }
            )
        context.source.sendSuccess({ message }, false)
        return 1
    }

    private fun sendCopyableJson(context: CommandContext<CommandSourceStack>, label: Component, json: String) {
        val message = label.copy().append(Component.literal(" "))
            .append(
                Component.translatable("message.svoshop.command.click_to_copy")
                    .withStyle(ChatFormatting.GREEN)
                    .withStyle { style ->
                        style.withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, json))
                            .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("message.svoshop.command.copy_json")))
                    }
            )
        context.source.sendSuccess({ message }, false)
    }

    private fun getTargetEntity(player: net.minecraft.world.entity.player.Player, distance: Double): Entity? {
        val eyePos = player.getEyePosition(1.0f)
        val lookVec = player.getViewVector(1.0f)
        val reachVec = eyePos.add(lookVec.x * distance, lookVec.y * distance, lookVec.z * distance)
        val aabb = player.boundingBox.expandTowards(lookVec.scale(distance)).inflate(1.0)
        return ProjectileUtil.getEntityHitResult(
            player,
            eyePos,
            reachVec,
            aabb,
            { !it.isSpectator && it.isPickable },
            distance * distance,
        )?.entity
    }

    private fun guessDisplayItem(entityType: String): String {
        return when {
            entityType.contains("horse") -> "minecraft:saddle"
            entityType.contains("cow") -> "minecraft:leather"
            entityType.contains("pig") -> "minecraft:porkchop"
            entityType.contains("sheep") -> "minecraft:white_wool"
            entityType.contains("villager") -> "minecraft:emerald"
            else -> "minecraft:spawn_egg"
        }
    }
}
