package ru.lavafrai.svogame.score.economy

import java.util.UUID

/** Standalone regression test, compiles together with MatchRewards.kt without Minecraft. */
fun main() {
    val policy = MatchRewards()
    val a = UUID(0, 1)
    val b = UUID(0, 2)
    check(policy.isKill(a, b, false))
    check(!policy.isKill(a, b, true))
    check(!policy.isKill(a, a, false))
    check(!policy.isKill(null, b, false))

    check(policy.zoneIntervals("round-1", a, 239, 240) == 0L)
    check(policy.zoneIntervals("round-1", b, 1, 240) == 0L)
    check(policy.zoneIntervals("round-1", a, 1, 240) == 1L)
    check(policy.zoneIntervals("round-1", a, 0, 240) == 0L)
    check(policy.zoneIntervals("round-1", b, 480, 240) == 2L)
    check(policy.zoneIntervals("round-1", b, 239, 240) == 1L)
    check(policy.zoneIntervals("round-1", a, 239, 240) == 0L)
    check(policy.zoneIntervals("round-2", a, 1, 240) == 0L)
    check(policy.zoneIntervals("round-2", a, 239, 240) == 1L)
    println("SvoShop kill and zone reward checks passed")
}
