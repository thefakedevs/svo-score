package ru.lavafrai.svogame.score.gui

import ru.lavafrai.svogame.score.shop.CasinoSnapshot
import ru.lavafrai.svogame.score.shop.SvoShopSnapshot

object SvoShopClientState {
    @Volatile
    var latestSnapshot: SvoShopSnapshot? = null

    @Volatile
    var latestCasinoSnapshot: CasinoSnapshot? = null
}
