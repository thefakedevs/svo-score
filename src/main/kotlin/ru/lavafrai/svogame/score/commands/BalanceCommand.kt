package ru.lavafrai.svogame.score.commands

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.context.CommandContext
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.network.chat.Component
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager

object BalanceCommand {
    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("balance")
                .executes(::checkBalance)
                .then(Commands.literal("send")
                    .then(
                    Commands.argument("target", EntityArgument.player())
                        .then(
                            Commands.argument("amount", IntegerArgumentType.integer(1)).executes(::payPlayer)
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
        val moneyManager = PlayerBalanceManager.get(player.level() as net.minecraft.server.level.ServerLevel)
        val balance = moneyManager.getBalance(player.uuid)

        context.source.sendSuccess({ Component.translatable("message.balance.info",balance).withStyle(ChatFormatting.GREEN) }, false)
        return 1
    }

    private fun checkOtherBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")

        if (targets.size == 1) {
            val target = targets.first()
            val moneyManager = PlayerBalanceManager.get(target.level() as net.minecraft.server.level.ServerLevel)
            val balance = moneyManager.getBalance(target.uuid)
            context.source.sendSuccess({ Component.literal("${target.name.string}'s balance: $balance").withStyle(ChatFormatting.GREEN) }, false)
        } else {
            val balanceInfo = targets.joinToString("\n") { target ->
                val moneyManager = PlayerBalanceManager.get(target.level() as net.minecraft.server.level.ServerLevel)
                val balance = moneyManager.getBalance(target.uuid)
                "  ${target.name.string}: $balance"
            }
            context.source.sendSuccess({ Component.literal("Balances:\n$balanceInfo").withStyle(ChatFormatting.GREEN) }, false)
        }

        return 1
    }

    private fun addBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")

        if (targets.size == 1) {
            val target = targets.first()
            val moneyManager = PlayerBalanceManager.get(target.level() as net.minecraft.server.level.ServerLevel)
            moneyManager.addBalance(target.uuid, amount)
            target.sendSystemMessage(Component.translatable("message.balance.added", amount, moneyManager.getBalance(target.uuid)).withStyle(ChatFormatting.GREEN))
            context.source.sendSuccess({ Component.literal("Added $amount to ${target.name.string}").withStyle(ChatFormatting.GREEN) }, true)
        } else {
            targets.forEach { target ->
                val moneyManager = PlayerBalanceManager.get(target.level() as net.minecraft.server.level.ServerLevel)
                moneyManager.addBalance(target.uuid, amount)
                target.sendSystemMessage(Component.translatable("message.balance.added", amount, moneyManager.getBalance(target.uuid)).withStyle(ChatFormatting.GREEN))
            }
            context.source.sendSuccess({ Component.literal("Added $amount to ${targets.size} players").withStyle(ChatFormatting.GREEN) }, true)
        }

        return 1
    }

    private fun removeBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")

        if (targets.size == 1) {
            val target = targets.first()
            val moneyManager = PlayerBalanceManager.get(target.level() as net.minecraft.server.level.ServerLevel)

            if (moneyManager.removeBalance(target.uuid, amount)) {
                context.source.sendSuccess({ Component.literal("Removed $amount from ${target.name.string}").withStyle(ChatFormatting.GREEN) }, true)
            } else {
                context.source.sendFailure(Component.literal("${target.name.string} does not have enough money."))
            }
        } else {
            targets.forEach { target ->
                val moneyManager = PlayerBalanceManager.get(target.level() as net.minecraft.server.level.ServerLevel)
                moneyManager.removeBalance(target.uuid, amount)
            }
            context.source.sendSuccess({ Component.literal("Removed $amount from ${targets.size} players").withStyle(ChatFormatting.GREEN) }, true)
        }
        return 1
    }

    private fun clearBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")

        if (targets.size == 1) {
            val target = targets.first()
            val moneyManager = PlayerBalanceManager.get(target.level() as net.minecraft.server.level.ServerLevel)
            moneyManager.setBalance(target.uuid, 0)
            context.source.sendSuccess({ Component.literal("Cleared balance of ${target.name.string}").withStyle(ChatFormatting.GREEN) }, true)
        } else {
            targets.forEach { target ->
                val moneyManager = PlayerBalanceManager.get(target.level() as net.minecraft.server.level.ServerLevel)
                moneyManager.setBalance(target.uuid, 0)
            }
            context.source.sendSuccess({ Component.literal("Cleared balance of ${targets.size} players").withStyle(ChatFormatting.GREEN) }, true)
        }
        return 1
    }

    private fun payPlayer(context: CommandContext<CommandSourceStack>): Int {
        val sender = context.source.playerOrException
        val target = EntityArgument.getPlayer(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")

        val moneyManager = PlayerBalanceManager.get(sender.level() as net.minecraft.server.level.ServerLevel)

        if (moneyManager.removeBalance(sender.uuid, amount)) {
            moneyManager.addBalance(target.uuid, amount)
            context.source.sendSuccess({ Component.translatable("message.pay.success", amount, target.name.string, moneyManager.getBalance(sender.uuid)).withStyle(ChatFormatting.GREEN) }, false)
            target.sendSystemMessage(Component.translatable("message.pay.recieve", amount, sender.name.string, moneyManager.getBalance(target.uuid)).withStyle(ChatFormatting.GREEN))
        } else {
            context.source.sendFailure(Component.translatable("message.pay.not_enough_money", moneyManager.getBalance(sender.uuid)).withStyle(ChatFormatting.RED))
        }
        return 1
    }
}

