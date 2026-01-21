package ru.lavafrai.svogame.score.economy

import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.saveddata.SavedData
import java.util.UUID

class PlayerBalanceManager: SavedData() {
    private val balances = HashMap<UUID, Int>()

    fun getBalance(player: UUID): Int {
        return balances.getOrDefault(player, 0)
    }

    fun setBalance(player: UUID, amount: Int) {
        balances[player] = amount
        setDirty()
    }

    fun addBalance(player: UUID, amount: Int) {
        setBalance(player, getBalance(player) + amount)
    }

    fun removeBalance(player: UUID, amount: Int): Boolean {
        val current = getBalance(player)
        if (current >= amount) {
            setBalance(player, current - amount)
            return true
        }
        return false
    }

    override fun save(tag: CompoundTag): CompoundTag {
        val balancesTag = CompoundTag()
        balances.forEach { (uuid, balance) ->
            balancesTag.putInt(uuid.toString(), balance)
        }
        tag.put("balances", balancesTag)
        return tag
    }

    companion object {
        fun load(tag: CompoundTag): PlayerBalanceManager {
            val data = PlayerBalanceManager()
            val balancesTag = tag.getCompound("balances")
            balancesTag.allKeys.forEach { key ->
                try {
                    data.balances[UUID.fromString(key)] = balancesTag.getInt(key)
                } catch (@Suppress("UNUSED_PARAMETER") e: Exception) {
                    // Ignore invalid UUIDs
                }
            }
            return data
        }

        fun get(level: ServerLevel): PlayerBalanceManager {
            return level.dataStorage.computeIfAbsent(
                ::load,
                ::PlayerBalanceManager,
                "svo_score_money"
            )
        }
    }
}

