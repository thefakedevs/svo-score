package ru.lavafrai.svogame.score.config

import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.GameRules
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoBalanceHudVisibilityPacket

object SvoShopGameRules {
    val SHOW_BALANCE_HUD: GameRules.Key<GameRules.BooleanValue> = GameRules.register(
        "showSvoBalanceHud",
        GameRules.Category.PLAYER,
        GameRules.BooleanValue.create(false) { server, rule ->
            syncBalanceHudVisibility(server, rule.get())
        },
    )

    fun register() {
        // Forces object initialization.
    }

    fun isBalanceHudVisible(server: MinecraftServer): Boolean {
        return server.gameRules.getBoolean(SHOW_BALANCE_HUD)
    }

    private fun syncBalanceHudVisibility(server: MinecraftServer, visible: Boolean) {
        server.playerList.players.forEach { player ->
            SvoShopNetwork.sendToPlayer(player, SvoBalanceHudVisibilityPacket(visible))
        }
    }
}
