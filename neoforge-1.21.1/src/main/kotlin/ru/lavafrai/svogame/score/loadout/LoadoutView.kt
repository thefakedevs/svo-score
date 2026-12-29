package ru.lavafrai.svogame.score.loadout

import net.minecraft.network.chat.Component
import java.util.UUID

internal const val LOADOUT_TAB = "svoshop:loadouts"

enum class LoadoutAction { BUY_SAVED, BUY_LAST, SAVE, REPLACE, DISMISS }
enum class LoadoutStatus { READY, EMPTY, MISSING, CLAIMED, DUPLICATE, TOO_LARGE }

data class LoadoutOffer(
    val status: LoadoutStatus,
    val price: Int = 0,
    val highlights: List<Component> = emptyList(),
    val other: Int = 0,
    val weapon: String = "",
    val skipped: Boolean = false,
) {
    fun affordable(balance: Int) = price == 0 || price <= balance
    fun available(balance: Int) = status == LoadoutStatus.READY && affordable(balance)
}

data class LoadoutView(
    val token: UUID,
    val saved: LoadoutOffer,
    val last: LoadoutOffer,
    val current: LoadoutOffer,
) {
    val hasSaved get() = saved.status != LoadoutStatus.EMPTY
}
