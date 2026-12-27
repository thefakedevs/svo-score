package ru.lavafrai.svogame.score.config

import ru.lavafrai.svogame.gameMod.shared.api.SvoGameRules
import ru.lavafrai.svogame.score.SvoShopMod
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.GameRules
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoBalanceHudVisibilityPacket

object SvoShopGameRules {
    private lateinit var showBalanceHud: GameRules.Key<GameRules.BooleanValue>

    fun register() {
        showBalanceHud = SvoGameRules.registerBoolean("showSvoBalanceHud", GameRules.Category.PLAYER, true) { server, rule ->
            syncBalanceHudVisibility(server, SvoShopMod.serverEnabled && rule.get())
        }
    }

    fun isBalanceHudVisible(server: MinecraftServer): Boolean {
        return SvoShopMod.serverEnabled && server.gameRules.getBoolean(showBalanceHud)
    }

    private fun syncBalanceHudVisibility(server: MinecraftServer, visible: Boolean) {
        server.playerList.players.forEach { player ->
            SvoShopNetwork.sendToPlayer(player, SvoBalanceHudVisibilityPacket(visible))
        }
    }
}
