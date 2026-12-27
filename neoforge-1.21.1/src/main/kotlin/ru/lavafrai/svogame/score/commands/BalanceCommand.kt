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
import ru.lavafrai.svogame.score.economy.BalanceChangeContext
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.misc.SvoShopFormatter.money
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.shop.SvoShopSessionService
import java.util.UUID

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
            { Component.translatable("message.svoshop.balance.info", money(balance.toLong())).withStyle(ChatFormatting.GREEN) },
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
                {
                    Component.translatable(
                        "message.svoshop.balance.other.single",
                        target.name,
                        money(balance.toLong()),
                    ).withStyle(ChatFormatting.GREEN)
                },
                false
            )
        } else {
            val message = Component.translatable("message.svoshop.balance.other.multiple.header").withStyle(ChatFormatting.GREEN)
            targets.forEach { target ->
                message.append("\n")
                message.append(
                    Component.translatable(
                        "message.svoshop.balance.other.multiple.entry",
                        target.name,
                        money(balanceManager(target).getBalance(target.uuid).toLong()),
                    ).withStyle(ChatFormatting.GREEN)
                )
            }
            context.source.sendSuccess({ message }, false)
        }
        return 1
    }

    private fun addBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")
        targets.forEach { target ->
            val moneyManager = balanceManager(target)
            moneyManager.addBalance(target.uuid, amount, adminContext(context, "admin_add"))
            target.sendSystemMessage(
                Component.translatable(
                    "message.svoshop.balance.add.receive",
                    money(amount.toLong()),
                    money(moneyManager.getBalance(target.uuid).toLong()),
                ).withStyle(ChatFormatting.GREEN)
            )
            refreshShop(target)
        }
        context.source.sendSuccess(
            {
                val targetLabel = if (targets.size == 1) {
                    targets.first().name
                } else {
                    Component.translatable("message.svoshop.balance.target.multiple", targets.size)
                }
                val key = if (targets.size == 1) {
                    "message.svoshop.balance.add.single"
                } else {
                    "message.svoshop.balance.add.multiple"
                }
                Component.translatable(key, money(amount.toLong()), targetLabel).withStyle(ChatFormatting.GREEN)
            },
            true
        )
        return 1
    }

    private fun removeBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")
        val updatedTargets = mutableListOf<ServerPlayer>()
        val failedTargets = mutableListOf<String>()

        targets.forEach { target ->
            if (balanceManager(target).removeBalance(target.uuid, amount, adminContext(context, "admin_remove"))) {
                refreshShop(target)
                updatedTargets += target
            } else {
                failedTargets += target.name.string
            }
        }

        if (updatedTargets.isNotEmpty()) {
            context.source.sendSuccess(
                {
                    val targetLabel = if (updatedTargets.size == 1) {
                        updatedTargets.first().name
                    } else {
                        Component.translatable("message.svoshop.balance.target.multiple", updatedTargets.size)
                    }
                    val key = if (updatedTargets.size == 1) {
                        "message.svoshop.balance.remove.single"
                    } else {
                        "message.svoshop.balance.remove.multiple"
                    }
                    Component.translatable(key, money(amount.toLong()), targetLabel).withStyle(ChatFormatting.GREEN)
                },
                true
            )
        }

        if (failedTargets.isNotEmpty()) {
            val failureTarget = if (failedTargets.size == 1) {
                Component.literal(failedTargets.first())
            } else {
                Component.translatable("message.svoshop.balance.target.multiple", failedTargets.size)
            }
            context.source.sendFailure(
                Component.translatable("message.svoshop.balance.remove.failed", money(amount.toLong()), failureTarget)
            )
        }
        return 1
    }

    private fun clearBalance(context: CommandContext<CommandSourceStack>): Int {
        val targets = EntityArgument.getPlayers(context, "target")
        targets.forEach { target ->
            balanceManager(target).setBalance(target.uuid, 0, adminContext(context, "admin_clear"))
            refreshShop(target)
        }
        context.source.sendSuccess(
            {
                val targetLabel = if (targets.size == 1) {
                    targets.first().name
                } else {
                    Component.translatable("message.svoshop.balance.target.multiple", targets.size)
                }
                val key = if (targets.size == 1) {
                    "message.svoshop.balance.clear.single"
                } else {
                    "message.svoshop.balance.clear.multiple"
                }
                Component.translatable(key, targetLabel).withStyle(ChatFormatting.GREEN)
            },
            true
        )
        return 1
    }

    private fun payPlayer(context: CommandContext<CommandSourceStack>): Int {
        val sender = context.source.playerOrException
        val target = EntityArgument.getPlayer(context, "target")
        val amount = IntegerArgumentType.getInteger(context, "amount")
        val moneyManager = balanceManager(sender)
        val transactionId = UUID.randomUUID().toString()

        if (moneyManager.removeBalance(
                sender.uuid,
                amount,
                BalanceChangeContext(
                    reason = "player_transfer_out",
                    actorId = sender.uuid.toString(),
                    counterpartyId = target.uuid.toString(),
                    transactionId = transactionId,
                )
            )
        ) {
            moneyManager.addBalance(
                target.uuid,
                amount,
                BalanceChangeContext(
                    reason = "player_transfer_in",
                    actorId = sender.uuid.toString(),
                    counterpartyId = sender.uuid.toString(),
                    transactionId = transactionId,
                )
            )
            refreshShop(sender)
            refreshShop(target)
            context.source.sendSuccess(
                {
                    Component.translatable(
                        "message.svoshop.pay.success",
                        money(amount.toLong()),
                        target.name.string,
                        money(moneyManager.getBalance(sender.uuid).toLong())
                    ).withStyle(ChatFormatting.GREEN)
                },
                false
            )
            target.sendSystemMessage(
                Component.translatable(
                    "message.svoshop.pay.receive",
                    money(amount.toLong()),
                    sender.name.string,
                    money(moneyManager.getBalance(target.uuid).toLong())
                ).withStyle(ChatFormatting.GREEN)
            )
        } else {
            context.source.sendFailure(
                Component.translatable(
                    "message.svoshop.pay.not_enough_money",
                    money(moneyManager.getBalance(sender.uuid).toLong())
                ).withStyle(ChatFormatting.RED)
            )
        }
        return 1
    }

    private fun balanceManager(player: ServerPlayer) = PlayerBalanceManager.get(player.serverLevel())

    private fun adminContext(context: CommandContext<CommandSourceStack>, reason: String): BalanceChangeContext {
        val actor = context.source.entity as? ServerPlayer
        val metadata = if (actor == null) {
            mapOf("actorName" to "server")
        } else {
            mapOf("actorName" to actor.scoreboardName)
        }
        return BalanceChangeContext(
            reason = reason,
            actorId = actor?.uuid?.toString(),
            metadata = metadata,
        )
    }

    private fun refreshShop(player: ServerPlayer) {
        if (!SvoShopSessionService.hasOpenSession(player.uuid)) {
            return
        }
        SvoShopSessionService.refreshAsync(player) { snapshot ->
            SvoShopNetwork.sendToPlayer(player, SvoShopSnapshotPacket(snapshot))
        }
    }
}
