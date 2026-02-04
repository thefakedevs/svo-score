package ru.lavafrai.svogame.score.events

import com.atsuishio.superbwarfare.data.vehicle.subdata.VehicleType
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.vehicle.Minecart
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
    private const val SUICIDE_PENALTY = 10000
    private const val TEAMKILL_PENALTY = 20000
    private const val FRAG_REWARD = 30000
    private const val FRAG_FINISH_REWARD = 30000
    private const val FRAG_ASSIST_REWARD = 10000

    private const val ASSIST_PERCENTAGE = 0.2;

    private const val CAR_REWARD = 100000
    private const val APC_REWARD = 400000
    private const val TANK_REWARD = 1000000
    private const val ARTILLERY_REWARD = 100000
    private const val HELICOPTER_REWARD = 900000

    private const val START_BONUS = 200_000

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
        val moneyManager = PlayerBalanceManager.get(player.level() as ServerLevel)

        val victimId = event.victim.uuid.toString()
        if (victimId.isNotEmpty() && !shouldGiveRewardForEntity(victimId)) {
            return
        }

        if (isSelfKill) {
            moneyManager.addBalance(player.uuid, -SUICIDE_PENALTY)
            RewardAnnouncer.announceSuicide(player, SUICIDE_PENALTY)
            return
        }

        if (teamkill) {
            moneyManager.addBalance(player.uuid, -TEAMKILL_PENALTY)
            RewardAnnouncer.announceTeamkillPenalty(player, TEAMKILL_PENALTY)
            return
        }

        val level = player.serverLevel()
        val topDamager = RewardAnnouncer.findServerPlayerByUuid(
            level,
            uuid = ((event.topDamager?.key) ?: return).uuid
        ) ?: return

        moneyManager.addBalance(topDamager.uuid, FRAG_REWARD)
        RewardAnnouncer.announceFragReward(topDamager, FRAG_REWARD)

        if (topDamager.uuid != player.uuid) {
            moneyManager.addBalance(player.uuid, FRAG_FINISH_REWARD)
            RewardAnnouncer.announceFragReward(player, FRAG_FINISH_REWARD)
        }

        val assists = event.sortedDamagers.filter {
            it.key.uuid != topDamager.uuid && it.key.uuid != player.uuid
        }.filter {
            it.value >= (event.totalDamage * ASSIST_PERCENTAGE)
        }.map { RewardAnnouncer.findServerPlayerByUuid(level, it.key.uuid) }

        for (assistPlayer in assists) {
            if (assistPlayer != null) {
                moneyManager.addBalance(assistPlayer.uuid, FRAG_ASSIST_REWARD)
                RewardAnnouncer.announceAssistReward(assistPlayer, FRAG_ASSIST_REWARD)
            }
        }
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
            VehicleType.CAR -> CAR_REWARD
            VehicleType.APC -> APC_REWARD
            VehicleType.TANK -> TANK_REWARD
            VehicleType.ARTILLERY -> ARTILLERY_REWARD
            VehicleType.HELICOPTER -> HELICOPTER_REWARD
            else -> return
        }

        val vehicleEntityId = vehicle.uuid.toString()
        if (vehicleEntityId.isNotEmpty() && !shouldGiveRewardForEntity(vehicleEntityId)) {
            return
        }

        if (vehicleOwner == player) {
            moneyManager.addBalance(player.uuid, -SUICIDE_PENALTY)
            RewardAnnouncer.announceSuicide(player, SUICIDE_PENALTY)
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
        moneyManager.addBalance(player.uuid, START_BONUS)
        RewardAnnouncer.announceStartBonus(player, START_BONUS)
        playersReceivedStartBonus.add(playerId)
    }
}
