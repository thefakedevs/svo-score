package ru.lavafrai.svogame.score.economy

import java.util.UUID

/** Called on the logical server thread. Zone events carry eligible time deltas, never wall time. */
internal class MatchRewards {
    private var matchId: String? = null
    private val pending = mutableMapOf<UUID, Int>()

    fun isKill(killer: UUID?, victim: UUID, teamKill: Boolean): Boolean =
        killer != null && killer != victim && !teamKill

    fun zoneIntervals(match: String, player: UUID, seconds: Int, interval: Int): Long {
        if (match.isBlank() || seconds <= 0 || interval <= 0) return 0
        if (matchId != match) {
            pending.clear()
            matchId = match
        }
        val elapsed = pending.getOrDefault(player, 0).toLong() + seconds
        pending[player] = (elapsed % interval).toInt()
        return elapsed / interval
    }
}
