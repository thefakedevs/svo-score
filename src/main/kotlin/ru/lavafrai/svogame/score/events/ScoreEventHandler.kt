package ru.lavafrai.svogame.score.events

import com.atsuishio.superbwarfare.data.vehicle.subdata.VehicleType
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.event.RegisterCommandsEvent
import net.minecraftforge.event.entity.player.PlayerEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import ru.lavafrai.svogame.gameMod.api.SvoGameApi
import ru.lavafrai.svogame.gameMod.api.events.GameStartedEvent
import ru.lavafrai.svogame.metrics.api.SvoFragEvent
import ru.lavafrai.svogame.metrics.api.SvoVehicleDestroyedEvent
import ru.lavafrai.svogame.score.SvoScoreMod
import ru.lavafrai.svogame.score.commands.BalanceCommand
import ru.lavafrai.svogame.score.commands.ReloadShopCommand
import ru.lavafrai.svogame.score.commands.SvoCommand
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.gui.RewardAnnouncer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Mod.EventBusSubscriber(modid = SvoScoreMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
object ScoreEventHandler {
    private val lastRewardTime: MutableMap<String, Long> = ConcurrentHashMap()
    private val rewardCooldownMs = TimeUnit.SECONDS.toMillis(5)
    private val playersReceivedStartBonus: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun shouldGiveRewardForEntity(entityId: String): Boolean {
        val now = System.currentTimeMillis()
        val last = lastRewardTime[entityId]
        return if (last == null || now - last >= rewardCooldownMs) {
            lastRewardTime[entityId] = now
            true
        } else {
            false
        }
    }

    @SubscribeEvent
    fun onRegisterCommands(event: RegisterCommandsEvent) {
        BalanceCommand.register(event.dispatcher)
        SvoCommand.register(event.dispatcher)
        ReloadShopCommand.register(event.dispatcher)
    }

    @SubscribeEvent
    fun onFrag(event: SvoFragEvent) {
        val player = event.killer ?: return
        val teamkill = event.isTeamKill
        val isSelfKill = event.victim == player
        val moneyManager = PlayerBalanceManager.get(player.level() as net.minecraft.server.level.ServerLevel)

        val victimId = event.victim.uuid.toString()
        if (victimId.isNotEmpty() && !shouldGiveRewardForEntity(victimId)) {
            return
        }

        if (isSelfKill) {
            val suicidePenalty = 10000
            moneyManager.addBalance(player.uuid, -suicidePenalty)
            RewardAnnouncer.announceSuicide(player, suicidePenalty)
            return
        }

        if (teamkill) {
            val penalty = 20000
            moneyManager.addBalance(player.uuid, -penalty)
            RewardAnnouncer.announceTeamkillPenalty(player, penalty)
            return
        }
        val reward = 30000
        moneyManager.addBalance(player.uuid, reward)
        RewardAnnouncer.announceFragReward(player, reward)

    }

    @SubscribeEvent
    fun onVehicleFrag(event: SvoVehicleDestroyedEvent) {
        val player = event.attacker as? ServerPlayer ?: return
        val vehicle = event.vehicle as? VehicleEntity ?: return
        val vehicleType = vehicle.vehicleType
        val vehicleOwner = event.vehicleOwnerPlayer ?: return
        val moneyManager = PlayerBalanceManager.get(player.level() as net.minecraft.server.level.ServerLevel)

        val ownerTeam = SvoGameApi.getPlayerTeam(vehicleOwner) ?: return
        val attackerTeam = SvoGameApi.getPlayerTeam(player) ?: return
        val isTeamKill = ownerTeam == attackerTeam

        val reward = when (vehicleType) {
            VehicleType.CAR -> 100000
            VehicleType.APC -> 400000
            VehicleType.TANK -> 1000000
            VehicleType.ARTILLERY -> 100000
            VehicleType.HELICOPTER -> 900000
            else -> return
        }

        val vehicleEntityId = vehicle.uuid.toString()
        if (vehicleEntityId.isNotEmpty() && !shouldGiveRewardForEntity(vehicleEntityId)) {
            return
        }

        if (vehicleOwner == player) {
            val suicidePenalty = 10000
            moneyManager.addBalance(player.uuid, -suicidePenalty)
            RewardAnnouncer.announceSuicide(player, suicidePenalty)
            return
        }

        if (isTeamKill) {
            moneyManager.addBalance(player.uuid, -reward)
            RewardAnnouncer.announceVehicleTeamkillPenalty(player, reward)
            return
        }
        moneyManager.addBalance(player.uuid, reward)
        RewardAnnouncer.announceVehicleFragReward(player, reward)
    }

    @SubscribeEvent
    fun onGameStarted(event: GameStartedEvent) {
        lastRewardTime.clear()
        playersReceivedStartBonus.clear()
    }

    @SubscribeEvent
    fun onPlayerJoin(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity as? ServerPlayer ?: return
        if (!SvoGameApi.isGameRunning()) {
            return
        }
        val playerId = player.uuid.toString()
        if (playersReceivedStartBonus.contains(playerId)) {
            return
        }
        val moneyManager = PlayerBalanceManager.get(player.level() as ServerLevel)
        val startBonus = 200_000
        moneyManager.addBalance(player.uuid, startBonus)
        RewardAnnouncer.announceStartBonus(player, startBonus)
        playersReceivedStartBonus.add(playerId)
    }
}
