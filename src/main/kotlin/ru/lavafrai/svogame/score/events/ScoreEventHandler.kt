package ru.lavafrai.svogame.score.events

import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import ru.lavafrai.svogame.score.SvoScoreMod
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import net.minecraftforge.event.RegisterCommandsEvent
import ru.lavafrai.svogame.metrics.api.SvoFragEvent
import ru.lavafrai.svogame.score.commands.BalanceCommand
import ru.lavafrai.svogame.score.commands.ReloadShopCommand
import ru.lavafrai.svogame.score.commands.SvoCommand

@Mod.EventBusSubscriber(modid = SvoScoreMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
object ScoreEventHandler {
    @SubscribeEvent
    fun onRegisterCommands(event: RegisterCommandsEvent) {
        BalanceCommand.register(event.dispatcher)
        SvoCommand.register(event.dispatcher)
        ReloadShopCommand.register(event.dispatcher)
    }

    @SubscribeEvent
    fun onFrag(event: SvoFragEvent) {
        val player = event.killer
        if (player is ServerPlayer) {
             val moneyManager = PlayerBalanceManager.get(player.level() as net.minecraft.server.level.ServerLevel)
             moneyManager.addBalance(player.uuid, 30000)
        }
    }
}
