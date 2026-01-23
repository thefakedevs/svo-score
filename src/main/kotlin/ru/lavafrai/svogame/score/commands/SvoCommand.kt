package ru.lavafrai.svogame.score.commands

import com.google.gson.GsonBuilder
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.context.CommandContext
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.economy.ShopProductConfig

object SvoCommand {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("svoshop")
                .then(
                    Commands.literal("export")
                        .requires { it.hasPermission(2) }
                        .executes(::exportItem)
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
}

