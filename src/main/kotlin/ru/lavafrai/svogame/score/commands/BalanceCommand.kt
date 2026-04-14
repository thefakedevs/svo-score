package ru.lavafrai.svogame.score.commands

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.context.CommandContext
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.shop.SvoShopSessionService

object BalanceCommand {
    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("balance")
                .executes(::checkBalance)
                .then(
                    Commands.literal("send")
                        .then(
                            Commands.argument("target", EntityArgument.player())
                                .then(
                                    Commands.argument("amount", IntegerArgumentType.integer(1))
                                        .executes(::payPlayer)
                                )
                        )
                )
                .then(
                    Commands.argument("target", EntityArgument.players())
                        .requires { it.hasPermission(2) }
                        .executes(::checkOtherBalance)
                )
                .then(
                    Commands.literal("add")
                        .requires { it.hasPermission(2) }
                        .then(
                            Commands.argument("target", EntityArgument.players())
                                .then(
                                    Commands.argument("amount", IntegerArgumentType.integer(1))
                                        .executes(::addBalance)
                                )
                        )
                )
                .then(
                    Commands.literal("remove")
                        .requires { it.hasPermission(2) }
                        .then(
                            Commands.argument("target", EntityArgument.players())
                                .then(
                                    Commands.argument("amount", IntegerArgumentType.integer(1))
                                        .executes(::removeBalance)
                                )
                        )
                )
                .then(
                    Commands.literal("clear")
                        .requires { it.hasPermission(2) }
                        .then(
                            Commands.argument("target", EntityArgument.players())
                                .executes(::clearBalance)
                        )
                )
        )
    }

    private fun checkBalance(context: CommandContext<CommandSourceStack>): Int {
        val player = context.source.playerOrException
        val balance = balanceManager(player).getBalance(player.uuid)
        context.source.sendSuccess(
            { Component.translatable("message.svoshop.balance.info", balance).withStyle(ChatFormatting.GREEN) },
            false
        )
        return 1
    }

    private fun checkOtherBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")
        if (targets.size == 1) {
            val target = targets.first()
            val balance = balanceManager(target).getBalance(target.uuid)
            context.source.sendSuccess(
                { Component.literal("${target.name.string}'s balance: $balance").withStyle(ChatFormatting.GREEN) },
                false
            )
        } else {
            val lines = targets.joinToString("\n") { target ->
                "  ${target.name.string}: ${balanceManager(target).getBalance(target.uuid)}"
            }
            context.source.sendSuccess({ Component.literal("Balances:\n$lines").withStyle(ChatFormatting.GREEN) }, false)
        }
        return 1
    }

    private fun addBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")
        balanceManager(target).addBalance(target.uuid, amount)
        refreshShop(target)
        context.source.sendSuccess(
            { Component.literal("Added $amount to ${target.name.string}").withStyle(ChatFormatting.GREEN) },
            true
        )
        return 1
    }

    private fun removeBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")
        if (balanceManager(target).removeBalance(target.uuid, amount)) {
            refreshShop(target)
            context.source.sendSuccess(
                { Component.literal("Removed $amount from ${target.name.string}").withStyle(ChatFormatting.GREEN) },
                true
            )
        } else {
            context.source.sendFailure(Component.literal("Player does not have enough money."))
        }
        return 1
    }

    private fun clearBalance(context: CommandContext<CommandSourceStack>): Int {
        val target = EntityArgument.getPlayer(context, "target")
        balanceManager(target).setBalance(target.uuid, 0)
        refreshShop(target)
        context.source.sendSuccess(
            { Component.literal("Cleared balance of ${target.name.string}").withStyle(ChatFormatting.GREEN) },
            true
        )
        return 1
    }

    private fun payPlayer(context: CommandContext<CommandSourceStack>): Int {
        val sender = context.source.playerOrException
        val target = EntityArgument.getPlayer(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")
        val moneyManager = balanceManager(sender)

        if (moneyManager.removeBalance(sender.uuid, amount)) {
            moneyManager.addBalance(target.uuid, amount)
            refreshShop(sender)
            refreshShop(target)
            context.source.sendSuccess(
                {
                    Component.translatable(
                        "message.svoshop.pay.success",
                        amount,
                        target.name.string,
                        moneyManager.getBalance(sender.uuid)
                    ).withStyle(ChatFormatting.GREEN)
                },
                false
            )
            target.sendSystemMessage(
                Component.translatable(
                    "message.svoshop.pay.receive",
                    amount,
                    sender.name.string,
                    moneyManager.getBalance(target.uuid)
                ).withStyle(ChatFormatting.GREEN)
            )
        } else {
            context.source.sendFailure(
                Component.translatable(
                    "message.svoshop.pay.not_enough_money",
                    moneyManager.getBalance(sender.uuid)
                ).withStyle(ChatFormatting.RED)
            )
        }
        return 1
    }

    private fun balanceManager(player: ServerPlayer) = PlayerBalanceManager.get(player.serverLevel())

    private fun refreshShop(player: ServerPlayer) {
        SvoShopSessionService.refreshIfOpen(player)?.let { snapshot ->
            SvoShopNetwork.sendToPlayer(player, SvoShopSnapshotPacket(snapshot))
        }
    }
}
