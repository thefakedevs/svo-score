package ru.lavafrai.svogame.score.events

import com.atsuishio.superbwarfare.data.vehicle.subdata.VehicleType
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.event.RegisterCommandsEvent
import net.minecraftforge.event.entity.player.PlayerEvent
import net.minecraftforge.event.TickEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.server.ServerLifecycleHooks
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.gameMod.shared.api.SvoGameApi
import ru.lavafrai.svogame.gameMod.shared.api.events.GameStartedEvent
import ru.lavafrai.svogame.metrics.api.SvoFragEvent
import ru.lavafrai.svogame.metrics.api.SvoMoneyMovementEvent
import ru.lavafrai.svogame.metrics.api.SvoVehicleDestroyedEvent
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.commands.BalanceCommand
import ru.lavafrai.svogame.score.commands.ReloadShopCommand
import ru.lavafrai.svogame.score.commands.SvoCommand
import ru.lavafrai.svogame.score.config.SvoShopGameRules
import ru.lavafrai.svogame.score.economy.BalanceChangeContext
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.gui.RewardAnnouncer
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoBalancePacket
import ru.lavafrai.svogame.score.network.packets.SvoBalanceHudVisibilityPacket
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.shop.CasinoOpeningService
import ru.lavafrai.svogame.score.shop.SvoShopSessionService
import ru.lavafrai.svogame.shared.models.SvoTeam
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Mod.EventBusSubscriber(modid = SvoShopMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
object SvoShopEventHandler {
    private const val SUICIDE_PENALTY = 10_000
    private const val TEAMKILL_PENALTY = 20_000
    private const val FRAG_REWARD = 30_000
    private const val FRAG_FINISH_REWARD = 30_000
    private const val FRAG_ASSIST_REWARD = 10_000
    private const val ASSIST_PERCENTAGE = 0.2
    private const val CAR_REWARD = 75_000
    private const val APC_REWARD = 100_000
    private const val TANK_REWARD = 700_000
    private const val ARTILLERY_REWARD = 100_000
    private const val VEHICLE_HELICOPTER_REWARD = 250_000
    private const val HELICOPTER_REWARD = 700_000
    private const val START_BONUS = 200_000
    private const val ATTACK_REWARD_MULTIPLIER_NUMERATOR = 12
    private const val ATTACK_REWARD_MULTIPLIER_DENOMINATOR = 10
    private const val ATTACK_PASSIVE_INCOME = 25_000
    private val attackPassiveIncomeIntervalMs = TimeUnit.MINUTES.toMillis(4)

    private val lastRewardTime: MutableMap<String, Long> = ConcurrentHashMap()
    private val rewardCooldownMs = TimeUnit.SECONDS.toMillis(5)
    private val playersReceivedStartBonus: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var lastAttackPassiveIncomeAtMs = System.currentTimeMillis()

    @SubscribeEvent
    fun onRegisterCommands(event: RegisterCommandsEvent) {
        BalanceCommand.register(event.dispatcher)
        SvoCommand.register(event.dispatcher)
        ReloadShopCommand.register(event.dispatcher)
    }

    @SubscribeEvent
    fun onServerTick(event: TickEvent.ServerTickEvent) {
        if (event.phase != TickEvent.Phase.END) {
            return
        }
        CasinoOpeningService.tick(event.server)
        payAttackPassiveIncome(event.server.playerList.players)
    }

    @SubscribeEvent
    fun onFrag(event: SvoFragEvent) {
        val player = event.killer ?: return
        val moneyManager = PlayerBalanceManager.get(player.serverLevel())
        val victimId = event.victim.uuid.toString()
        if (victimId.isNotEmpty() && !shouldGiveRewardForEntity(victimId)) {
            return
        }

        if (event.victim == player) {
            moneyManager.addBalance(
                player.uuid,
                -SUICIDE_PENALTY,
                BalanceChangeContext(
                    reason = "suicide_penalty",
                    actorId = player.uuid.toString(),
                    metadata = mapOf("victimId" to event.victim.uuid.toString()),
                )
            )
            RewardAnnouncer.announceSuicide(player, SUICIDE_PENALTY)
            refreshShop(player)
            return
        }

        if (event.isTeamKill) {
            val victimUuid = event.victim.uuid
            moneyManager.addBalance(
                player.uuid,
                -TEAMKILL_PENALTY,
                BalanceChangeContext(
                    reason = "teamkill_penalty",
                    actorId = player.uuid.toString(),
                    counterpartyId = victimUuid.toString(),
                )
            )
            moneyManager.addBalance(
                victimUuid,
                TEAMKILL_PENALTY,
                BalanceChangeContext(
                    reason = "teamkill_compensation",
                    actorId = player.uuid.toString(),
                    counterpartyId = player.uuid.toString(),
                )
            )
            RewardAnnouncer.announceTeamkillPenalty(player, TEAMKILL_PENALTY)
            refreshShop(player)
            RewardAnnouncer.findServerPlayerByUuid(player.serverLevel(), victimUuid)?.let(::refreshShop)
            return
        }

        val level = player.serverLevel()
        val topDamager = RewardAnnouncer.findServerPlayerByUuid(level, event.topDamager?.key?.uuid ?: return) ?: return
        addRewardBalance(
            topDamager,
            FRAG_REWARD,
            BalanceChangeContext(
                reason = "frag_reward",
                actorId = topDamager.uuid.toString(),
                counterpartyId = event.victim.uuid.toString(),
                metadata = mapOf("damage" to (event.topDamager?.value?.toString() ?: "")),
            )
        )
        RewardAnnouncer.announceFragReward(topDamager, rewardAmount(topDamager, FRAG_REWARD))
        refreshShop(topDamager)

        if (topDamager.uuid != player.uuid) {
            addRewardBalance(
                player,
                FRAG_FINISH_REWARD,
                BalanceChangeContext(
                    reason = "frag_finish_reward",
                    actorId = player.uuid.toString(),
                    counterpartyId = event.victim.uuid.toString(),
                )
            )
            RewardAnnouncer.announceFragFinishReward(player, rewardAmount(player, FRAG_FINISH_REWARD))
            refreshShop(player)
        }

        event.sortedDamagers
            .filter { it.key.uuid != topDamager.uuid && it.key.uuid != player.uuid }
            .filter { it.value >= (event.totalDamage * ASSIST_PERCENTAGE) }
            .mapNotNull { RewardAnnouncer.findServerPlayerByUuid(level, it.key.uuid) }
            .forEach { assistPlayer ->
                val assistDamage = event.sortedDamagers
                    .firstOrNull { it.key.uuid == assistPlayer.uuid }
                    ?.value
                    ?.toString()
                    ?: ""
                addRewardBalance(
                    assistPlayer,
                    FRAG_ASSIST_REWARD,
                    BalanceChangeContext(
                        reason = "frag_assist_reward",
                        actorId = assistPlayer.uuid.toString(),
                        counterpartyId = event.victim.uuid.toString(),
                        metadata = mapOf("damage" to assistDamage),
                    )
                )
                RewardAnnouncer.announceAssistReward(assistPlayer, rewardAmount(assistPlayer, FRAG_ASSIST_REWARD))
                refreshShop(assistPlayer)
            }
    }

    @SubscribeEvent
    fun onVehicleFrag(event: SvoVehicleDestroyedEvent) {
        val player = event.attacker as? ServerPlayer ?: return
        val vehicle = event.vehicle as? VehicleEntity ?: return
        val vehicleOwner = event.vehicleOwnerPlayer ?: return
        val reward = when (vehicle.vehicleType) {
            VehicleType.CAR -> CAR_REWARD
            VehicleType.APC -> APC_REWARD
            VehicleType.TANK -> TANK_REWARD
            VehicleType.ARTILLERY -> ARTILLERY_REWARD
            VehicleType.HELICOPTER -> if (isTransportHelicopter(vehicle)) {
                VEHICLE_HELICOPTER_REWARD
            } else {
                HELICOPTER_REWARD
            }
            else -> return
        }

        val vehicleEntityId = vehicle.uuid.toString()
        if (vehicleEntityId.isNotEmpty() && !shouldGiveRewardForEntity(vehicleEntityId)) {
            return
        }

        val moneyManager = PlayerBalanceManager.get(player.serverLevel())
        val ownerTeam = SvoGameApi.getPlayerTeam(vehicleOwner) ?: return
        val attackerTeam = SvoGameApi.getPlayerTeam(player) ?: return
        val isTeamKill = ownerTeam == attackerTeam

        if (vehicleOwner == player) {
            moneyManager.addBalance(
                player.uuid,
                -SUICIDE_PENALTY,
                BalanceChangeContext(
                    reason = "suicide_penalty",
                    actorId = player.uuid.toString(),
                    metadata = mapOf(
                        "vehicleEntityId" to vehicle.uuid.toString(),
                        "vehicleType" to vehicle.vehicleType.name,
                    ),
                )
            )
            RewardAnnouncer.announceSuicide(player, SUICIDE_PENALTY)
            refreshShop(player)
            return
        }

        if (isTeamKill) {
            moneyManager.addBalance(
                player.uuid,
                -reward,
                BalanceChangeContext(
                    reason = "vehicle_teamkill_penalty",
                    actorId = player.uuid.toString(),
                    counterpartyId = vehicleOwner.uuid.toString(),
                    metadata = mapOf(
                        "vehicleEntityId" to vehicle.uuid.toString(),
                        "vehicleType" to vehicle.vehicleType.name,
                    ),
                )
            )
            RewardAnnouncer.announceVehicleTeamkillPenalty(player, reward)
            refreshShop(player)
            return
        }

        addRewardBalance(
            player,
            reward,
            BalanceChangeContext(
                reason = "vehicle_destroy_reward",
                actorId = player.uuid.toString(),
                counterpartyId = vehicleOwner.uuid.toString(),
                metadata = mapOf(
                    "vehicleEntityId" to vehicle.uuid.toString(),
                    "vehicleType" to vehicle.vehicleType.name,
                ),
            )
        )
        RewardAnnouncer.announceVehicleFragReward(player, rewardAmount(player, reward))
        refreshShop(player)
    }

    @SubscribeEvent
    fun onGameStarted(event: GameStartedEvent) {
        lastRewardTime.clear()
        playersReceivedStartBonus.clear()
        lastAttackPassiveIncomeAtMs = System.currentTimeMillis()
    }

    @SubscribeEvent
    fun onPlayerJoin(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity as? ServerPlayer ?: return
        syncBalance(player)
        syncBalanceHudVisibility(player)
        if (!SvoGameApi.isGameRunning()) {
            return
        }
        if (!playersReceivedStartBonus.add(player.uuid.toString())) {
            return
        }

        addRewardBalance(
            player,
            START_BONUS,
            BalanceChangeContext(
                reason = "game_start_bonus",
                actorId = player.uuid.toString(),
            )
        )
        RewardAnnouncer.announceStartBonus(player, rewardAmount(player, START_BONUS))
        refreshShop(player)
    }

    @SubscribeEvent
    fun onMoneyMovement(event: SvoMoneyMovementEvent) {
        val playerUuid = runCatching { java.util.UUID.fromString(event.playerId) }.getOrNull() ?: return
        val player = ServerLifecycleHooks.getCurrentServer()?.playerList?.getPlayer(playerUuid) ?: return
        SvoShopNetwork.sendToPlayer(player, SvoBalancePacket(event.balanceAfter))
    }

    private fun payAttackPassiveIncome(players: List<ServerPlayer>) {
        if (!SvoGameApi.isGameRunning()) {
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastAttackPassiveIncomeAtMs < attackPassiveIncomeIntervalMs) {
            return
        }

        lastAttackPassiveIncomeAtMs = now
        players
            .filter { SvoGameApi.getPlayerTeam(it) == SvoTeam.Attack }
            .forEach { player ->
                PlayerBalanceManager.get(player.serverLevel()).addBalance(
                    player.uuid,
                    ATTACK_PASSIVE_INCOME,
                    BalanceChangeContext(
                        reason = "attack_passive_income",
                        actorId = player.uuid.toString(),
                    )
                )
                refreshShop(player)
            }
    }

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

    private fun isTransportHelicopter(vehicle: VehicleEntity): Boolean {
        val entityId = ForgeRegistries.ENTITY_TYPES.getKey(vehicle.type)?.toString()
        return entityId == "vvp:uh60" || entityId == "vvp:mi_8"
    }

    private fun addRewardBalance(player: ServerPlayer, baseAmount: Int, context: BalanceChangeContext) {
        PlayerBalanceManager.get(player.serverLevel()).addBalance(
            player.uuid,
            rewardAmount(player, baseAmount),
            context,
        )
    }

    private fun rewardAmount(player: ServerPlayer, baseAmount: Int): Int {
        if (baseAmount <= 0 || SvoGameApi.getPlayerTeam(player) != SvoTeam.Attack) {
            return baseAmount
        }
        return baseAmount * ATTACK_REWARD_MULTIPLIER_NUMERATOR / ATTACK_REWARD_MULTIPLIER_DENOMINATOR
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
