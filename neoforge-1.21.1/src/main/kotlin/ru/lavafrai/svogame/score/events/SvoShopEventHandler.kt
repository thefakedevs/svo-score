package ru.lavafrai.svogame.score.events

import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.event.RegisterCommandsEvent
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.neoforge.event.tick.ServerTickEvent
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.server.ServerLifecycleHooks
import ru.lavafrai.svogame.metrics.api.SvoFragEvent
import ru.lavafrai.svogame.metrics.api.SvoMoneyMovementEvent
import ru.lavafrai.svogame.score.commands.BalanceCommand
import ru.lavafrai.svogame.score.commands.ReloadShopCommand
import ru.lavafrai.svogame.score.commands.SvoCommand
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import ru.lavafrai.svogame.score.config.SvoShopGameRules
import ru.lavafrai.svogame.score.economy.BalanceChangeContext
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.gui.RewardAnnouncer
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoBalancePacket
import ru.lavafrai.svogame.score.network.packets.SvoBalanceHudVisibilityPacket
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.shop.CasinoOpeningService
import ru.lavafrai.svogame.score.shop.SvoShopSessionService
import ru.lavafrai.svogame.runtime.ZonePresenceEvent
import ru.lavafrai.svogame.runtime.TriggerPayoutEvent
import ru.lavafrai.svogame.gameMod.shared.modes.ActiveModeGuard
import ru.lavafrai.svogame.gameMod.shared.api.SvoTeamResolver
import ru.lavafrai.svogame.gameMod.shared.runtime.MatchRuntimeAccess
import ru.lavafrai.svogame.gameMod.trigger.TriggerMode
import net.minecraft.world.damagesource.DamageTypes
import ru.lavafrai.svogame.score.economy.MatchRewards

object SvoShopEventHandler {
    private var rewards = MatchRewards()

    @SubscribeEvent
    fun onRegisterCommands(event: RegisterCommandsEvent) {
        BalanceCommand.register(event.dispatcher)
        SvoCommand.register(event.dispatcher)
        ReloadShopCommand.register(event.dispatcher)
    }

    @SubscribeEvent
    fun onServerStarting(event: net.neoforged.neoforge.event.server.ServerStartingEvent) {
        rewards = MatchRewards()
        ShopConfigManager.load(event.server)
    }

    @SubscribeEvent
    fun onServerTick(event: ServerTickEvent.Post) {
        CasinoOpeningService.tick(event.server)
    }

    @SubscribeEvent
    fun onFrag(event: SvoFragEvent) {
        val killer = event.killer ?: return
        if (ActiveModeGuard.isActive(TriggerMode.id)) {
            if (!TriggerMode.inBattle() || killer.uuid == event.victim.uuid ||
                event.damageSourceType.`is`(DamageTypes.GENERIC_KILL)) return
            val side = SvoTeamResolver.resolve(killer).teamId ?: return
            val target = SvoTeamResolver.resolve(event.victim).teamId ?: return
            if (side == target) {
                transferPenalty(killer, event.victim)
                return
            }
        }
        if (!rewards.isKill(killer.uuid, event.victim.uuid, event.isTeamKill)) return
        award(killer, SvoShopCommonConfig.fragReward.get().toLong(), BalanceChangeContext(
            reason = "frag_reward",
            actorId = killer.uuid.toString(),
            counterpartyId = event.victim.uuid.toString(),
        ))
    }

    private fun transferPenalty(killer: ServerPlayer, victim: ServerPlayer) {
        val from = PlayerBalanceManager.get(killer.serverLevel())
        val to = PlayerBalanceManager.get(victim.serverLevel())
        val amount = minOf(SvoShopCommonConfig.teamkillPenalty.get().toLong(),
            from.getBalance(killer.uuid).toLong() - Int.MIN_VALUE,
            Int.MAX_VALUE.toLong() - to.getBalance(victim.uuid)).toInt()
        if (amount <= 0) return
        val transaction = java.util.UUID.randomUUID().toString()
        from.addBalance(killer.uuid, -amount, BalanceChangeContext(
            "teamkill_penalty", killer.stringUUID, victim.stringUUID, transaction))
        to.addBalance(victim.uuid, amount, BalanceChangeContext(
            "teamkill_compensation", killer.stringUUID, killer.stringUUID, transaction))
        RewardAnnouncer.announce(killer, "teamkill_penalty", amount)
        RewardAnnouncer.announce(victim, "teamkill_compensation", amount)
        refreshShop(killer)
        refreshShop(victim)
    }

    @SubscribeEvent
    fun onTriggerPayout(event: TriggerPayoutEvent) {
        if (!TriggerMode.inBattle() || MatchRuntimeAccess.currentOrNull()?.getOngoingGameOrNull()?.gameId != event.matchId) return
        val amount = if (event.fullTrigger) SvoShopCommonConfig.triggerReward.get() else SvoShopCommonConfig.triggerAreaReward.get()
        award(event.player, amount.toLong(), BalanceChangeContext(
            reason = if (event.fullTrigger) "trigger_reward" else "trigger_area_reward",
            actorId = event.player.stringUUID,
            metadata = mapOf("matchId" to event.matchId.toString(), "seconds" to event.seconds.toString()),
        ))
    }

    @SubscribeEvent
    fun onZonePresence(event: ZonePresenceEvent) {
        if (ActiveModeGuard.isActive(TriggerMode.id)) return
        val interval = SvoShopCommonConfig.zoneIntervalSeconds.get()
        val periods = rewards.zoneIntervals(event.matchId, event.player.uuid, event.seconds, interval)
        if (periods == 0L) return
        award(event.player, periods * SvoShopCommonConfig.zoneReward.get(), BalanceChangeContext(
            reason = "zone_reward",
            actorId = event.player.uuid.toString(),
            metadata = mapOf("matchId" to event.matchId, "seconds" to (interval * periods).toString()),
        ))
    }

    private fun award(player: ServerPlayer, amount: Long, context: BalanceChangeContext) {
        val money = PlayerBalanceManager.get(player.serverLevel())
        val grant = minOf(amount, Int.MAX_VALUE.toLong() - money.getBalance(player.uuid), Int.MAX_VALUE.toLong())
        if (grant <= 0) return
        money.addBalance(player.uuid, grant.toInt(), context)
        RewardAnnouncer.announce(player, context.reason, grant.toInt())
        refreshShop(player)
    }

    @SubscribeEvent
    fun onPlayerJoin(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity as? ServerPlayer ?: return
        syncBalance(player)
        syncBalanceHudVisibility(player)
    }

    @SubscribeEvent
    fun onDimensionChange(event: PlayerEvent.PlayerChangedDimensionEvent) {
        val player = event.entity as? ServerPlayer ?: return
        syncBalance(player)
        syncBalanceHudVisibility(player)
    }

    @SubscribeEvent
    fun onMoneyMovement(event: SvoMoneyMovementEvent) {
        val playerUuid = runCatching { java.util.UUID.fromString(event.playerId) }.getOrNull() ?: return
        val player = ServerLifecycleHooks.getCurrentServer()?.playerList?.getPlayer(playerUuid) ?: return
        SvoShopNetwork.sendToPlayer(player, SvoBalancePacket(event.balanceAfter))
    }

    private fun refreshShop(player: ServerPlayer) {
        if (!SvoShopSessionService.hasOpenSession(player.uuid)) {
            return
        }
        SvoShopSessionService.refreshAsync(player) { snapshot ->
            SvoShopNetwork.sendToPlayer(player, SvoShopSnapshotPacket(snapshot))
        }
    }

    private fun syncBalance(player: ServerPlayer) {
        val balance = PlayerBalanceManager.get(player.serverLevel()).getBalance(player.uuid)
        SvoShopNetwork.sendToPlayer(player, SvoBalancePacket(balance))
    }

    private fun syncBalanceHudVisibility(player: ServerPlayer) {
        val visible = SvoShopGameRules.isBalanceHudVisible(player.server)
        SvoShopNetwork.sendToPlayer(player, SvoBalanceHudVisibilityPacket(visible))
    }
}
