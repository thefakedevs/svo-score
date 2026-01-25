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
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopProductConfig

object SvoCommand {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    
    // Предложения для категорий платформ
    private val CATEGORY_SUGGESTIONS = SuggestionProvider<CommandSourceStack> { _, builder ->
        val categories = mutableSetOf("animals", "vehicles", "npcs", "monsters", "misc")
        
        // Добавляем категории из текущего конфига
        ShopConfigManager.getTabs().forEach { tab ->
            tab.products.forEach { product ->
                if (product is ru.lavafrai.svogame.score.economy.ShopProduct.EntityProduct) {
                    categories.addAll(product.spawnCategories)
                }
            }
        }
        
        SharedSuggestionProvider.suggest(categories, builder)
    }

    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("svoshop")
                .then(
                    Commands.literal("export")
                        .requires { it.hasPermission(2) }
                        .then(
                            Commands.literal("item")
                                .executes(::exportItem)
                        )
                        .then(
                            Commands.literal("entity")
                                .executes(::exportEntity)
                        )
                        .then(
                            Commands.literal("platform")
                                .then(
                                    Commands.argument("name", StringArgumentType.string())
                                        .then(
                                            Commands.argument("category", StringArgumentType.word())
                                                .suggests(CATEGORY_SUGGESTIONS)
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

    private fun exportItem(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val itemStack = player.mainHandItem

        if (itemStack.isEmpty) {
            context.source.sendFailure(Component.literal("Hold an item to export"))
            return 0
        }

        val itemId = ForgeRegistries.ITEMS.getKey(itemStack.item).toString()

        val exportStack = itemStack.copy()
        val tag = exportStack.tag
        if (tag != null) {
            val hadPrice = tag.contains("price")
            tag.remove("price")
            tag.remove("svo_shop_filters")

            if (hadPrice && tag.contains("display", 10)) {
                val display = tag.getCompound("display")
                if (display.contains("Lore", 9)) {
                    val lore = display.getList("Lore", 8)
                    if (lore.isNotEmpty()) {
                        lore.removeAt(lore.size - 1)
                    }
                }
            }
        }

        // If tag is empty after removal, set it to null to avoid "{}"
        if (tag != null && tag.isEmpty) {
            exportStack.tag = null
        }

        val finalTag = exportStack.tag

        val config = ShopProductConfig(
            type = "item",
            item = itemId,
            count = exportStack.count,
            price = 100,
            nbt = finalTag?.toString() // This will include display tag etc.
        )

        val json = gson.toJson(config)

        val message = Component.literal("Item exported! ")
            .append(
                Component.literal("[Click to Copy]")
                    .withStyle(ChatFormatting.GREEN)
                    .withStyle { style ->
                        style.withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, json))
                            .withHoverEvent(
                                HoverEvent(
                                    HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("Click to copy JSON")
                                )
                            )
                    }
            )

        context.source.sendSuccess({ message }, false)
        return 1
    }

    private fun exportEntity(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        
        // Находим сущность, на которую смотрит игрок
        val entity = getTargetEntity(player, 10.0)
        
        if (entity == null) {
            context.source.sendFailure(Component.literal("Look at an entity to export"))
            return 0
        }
        
        // Игнорируем выброшенные предметы и игроков
        if (entity is ItemEntity) {
            context.source.sendFailure(Component.literal("Cannot export item entities. Use /svoshop export item instead"))
            return 0
        }
        
        if (entity is net.minecraft.world.entity.player.Player) {
            context.source.sendFailure(Component.literal("Cannot export players"))
            return 0
        }
        
        val entityType = ForgeRegistries.ENTITY_TYPES.getKey(entity.type).toString()
        
        // Копируем NBT сущности
        val nbt = entity.serializeNBT()
        
        // Удаляем технические теги
        nbt.remove("UUID")
        nbt.remove("Pos")
        nbt.remove("Motion")
        nbt.remove("Rotation")
        nbt.remove("FallDistance")
        nbt.remove("Fire")
        nbt.remove("Air")
        nbt.remove("OnGround")
        nbt.remove("Dimension")
        nbt.remove("PortalCooldown")
        nbt.remove("WorldUUIDLeast")
        nbt.remove("WorldUUIDMost")
        
        val nbtString = if (nbt.isEmpty) null else nbt.toString()
        
        // Определяем displayItem на основе типа сущности
        val displayItem = when {
            entityType.contains("horse") -> "minecraft:saddle"
            entityType.contains("cow") -> "minecraft:leather"
            entityType.contains("pig") -> "minecraft:porkchop"
            entityType.contains("sheep") -> "minecraft:white_wool"
            entityType.contains("chicken") -> "minecraft:egg"
            entityType.contains("wolf") -> "minecraft:bone"
            entityType.contains("cat") -> "minecraft:string"
            entityType.contains("villager") -> "minecraft:emerald"
            entityType.contains("iron_golem") -> "minecraft:iron_block"
            else -> "minecraft:spawn_egg"
        }
        
        val config = ShopProductConfig(
            type = "entity",
            entityType = entityType,
            displayItem = displayItem,
            displayCount = 1,
            spawnCategories = listOf("animals"), // По умолчанию, можно изменить вручную
            price = 500,
            nbt = nbtString,
            lore = listOf("Exported entity")
        )
        
        val json = gson.toJson(config)
        
        val message = Component.literal("Entity exported! ")
            .append(Component.literal("($entityType) ").withStyle(ChatFormatting.GRAY))
            .append(
                Component.literal("[Click to Copy]")
                    .withStyle(ChatFormatting.GREEN)
                    .withStyle { style ->
                        style.withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, json))
                            .withHoverEvent(
                                HoverEvent(
                                    HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("Click to copy JSON\n\nNote: Check spawnCategories field!")
                                )
                            )
                    }
            )
        
        context.source.sendSuccess({ message }, false)
        return 1
    }

    private fun exportAuto(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val itemStack = player.mainHandItem
        
        // Если держит предмет - экспортируем предмет
        if (!itemStack.isEmpty) {
            return exportItem(context)
        }
        
        // Иначе пытаемся экспортировать сущность
        val entity = getTargetEntity(player, 10.0)
        if (entity != null && entity !is ItemEntity && entity !is net.minecraft.world.entity.player.Player) {
            return exportEntity(context)
        }
        
        context.source.sendFailure(Component.literal("Hold an item or look at an entity to export"))
        return 0
    }

    private fun getTargetEntity(player: net.minecraft.world.entity.player.Player, distance: Double): Entity? {
        val eyePos = player.getEyePosition(1.0f)
        val lookVec = player.getViewVector(1.0f)
        val reachVec = eyePos.add(lookVec.x * distance, lookVec.y * distance, lookVec.z * distance)
        
        val aabb = player.boundingBox.expandTowards(lookVec.scale(distance)).inflate(1.0)
        
        val result = ProjectileUtil.getEntityHitResult(
            player,
            eyePos,
            reachVec,
            aabb,
            { !it.isSpectator && it.isPickable },
            distance * distance
        )
        
        return result?.entity
    }

    private fun exportPlatform(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        
        val pos = player.position()
        val yaw = player.yRot
        val world = player.level().dimension().location().toString()
        
        // Создаем конфиг платформы
        val platformConfig = mapOf(
            "name" to "Платформа 1",
            "category" to "animals",
            "x" to pos.x,
            "y" to pos.y,
            "z" to pos.z,
            "world" to world,
            "checkRadius" to 5.0,
            "yaw" to yaw
        )
        
        val json = gson.toJson(platformConfig)
        
        val message = Component.literal("Platform exported! ")
            .append(Component.literal("(${String.format("%.1f, %.1f, %.1f", pos.x, pos.y, pos.z)}) ").withStyle(ChatFormatting.GRAY))
            .append(
                Component.literal("[Click to Copy]")
                    .withStyle(ChatFormatting.GREEN)
                    .withStyle { style ->
                        style.withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, json))
                            .withHoverEvent(
                                HoverEvent(
                                    HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("Click to copy JSON\n\nNote: Edit name and category!")
                                )
                            )
                    }
            )
        
        context.source.sendSuccess({ message }, false)
        return 1
    }

    private fun exportPlatformWithArgs(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        
        val name = StringArgumentType.getString(context, "name")
        val category = StringArgumentType.getString(context, "category")
        
        val pos = player.position()
        val yaw = player.yRot
        val world = player.level().dimension().location().toString()
        
        // Создаем конфиг платформы
        val platformConfig = mapOf(
            "name" to name,
            "category" to category,
            "x" to pos.x,
            "y" to pos.y,
            "z" to pos.z,
            "world" to world,
            "checkRadius" to 5.0,
            "yaw" to yaw
        )
        
        val json = gson.toJson(platformConfig)
        
        val message = Component.literal("Platform exported! ")
            .append(Component.literal("\"$name\" ").withStyle(ChatFormatting.AQUA))
            .append(Component.literal("[$category] ").withStyle(ChatFormatting.YELLOW))
            .append(Component.literal("(${String.format("%.1f, %.1f, %.1f", pos.x, pos.y, pos.z)}) ").withStyle(ChatFormatting.GRAY))
            .append(
                Component.literal("[Click to Copy]")
                    .withStyle(ChatFormatting.GREEN)
                    .withStyle { style ->
                        style.withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, json))
                            .withHoverEvent(
                                HoverEvent(
                                    HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("Click to copy JSON")
                                )
                            )
                    }
            )
        
        context.source.sendSuccess({ message }, false)
        return 1
    }

    private fun showRotation(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        
        val yaw = player.yRot
        
        val message = Component.literal("Your yaw (rotation): ")
            .withStyle(ChatFormatting.YELLOW)
            .append(Component.literal("$yaw").withStyle(ChatFormatting.WHITE))
            .append(Component.literal("  "))
            .append(
                Component.literal("[Copy]")
                    .withStyle(ChatFormatting.GREEN)
                    .withStyle { style ->
                        style.withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, yaw.toString()))
                            .withHoverEvent(
                                HoverEvent(
                                    HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("Click to copy yaw value")
                                )
                            )
                    }
            )
        
        context.source.sendSuccess({ message }, false)
        return 1
    }
}

