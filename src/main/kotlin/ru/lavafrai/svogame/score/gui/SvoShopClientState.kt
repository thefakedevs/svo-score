package ru.lavafrai.svogame.score.gui

import ru.lavafrai.svogame.score.shop.CasinoSnapshot
import ru.lavafrai.svogame.score.shop.SvoShopSnapshot

object SvoShopClientState {
    @Volatile
    var latestBalance: Int? = null

    @Volatile
    var balanceHudVisible: Boolean = false

    @Volatile
    var latestSnapshot: SvoShopSnapshot? = null

    @Volatile
    var latestCasinoSnapshot: CasinoSnapshot? = null

    fun resetServerState() {
        latestBalance = null
        balanceHudVisible = false
        latestSnapshot = null
        latestCasinoSnapshot = null
    }
}
