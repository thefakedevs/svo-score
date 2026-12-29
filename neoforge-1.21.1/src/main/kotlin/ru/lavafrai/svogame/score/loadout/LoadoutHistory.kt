package ru.lavafrai.svogame.score.loadout

import com.mojang.logging.LogUtils
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.NbtIo
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Player
import net.neoforged.fml.loading.FMLPaths
import ru.lavafrai.svogame.score.economy.ShopProduct
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A regular sale references a whole product. Inventory saves reference the exact slot and quantity. */
internal data class LoadoutLine(
    val id: String,
    val slot: Int? = null,
    val count: Int = 1,
    val mounts: Map<String, String> = emptyMap(),
) {
    fun encode() = CompoundTag().apply {
        putString("id", this@LoadoutLine.id)
        if (slot != null) {
            putInt("slot", slot)
            putInt("count", count)
            if (mounts.isNotEmpty()) put("mounts", CompoundTag().apply { mounts.forEach(::putString) })
        }
    }

    companion object {
        fun decode(tag: CompoundTag): LoadoutLine {
            val id = tag.getString("id")
            if (!tag.contains("slot")) return LoadoutLine(id)
            val mounts = tag.getCompound("mounts")
            return LoadoutLine(id, tag.getInt("slot"), tag.getInt("count"), mounts.allKeys.associateWith(mounts::getString))
        }
    }
}

/** Persistent state contains catalogue references only, never raw inventory data or prices. */
internal object LoadoutHistory {
    private val logger = LogUtils.getLogger()
    private const val KEY = "svoshop:loadouts"
    private const val SAVED = "saved"
    private const val LAST = "last"
    private const val CURRENT = "current"
    const val MAX_ORDERS = 128

    fun supports(product: ShopProduct) = product is ShopProduct.ItemProduct ||
        (product is ShopProduct.PaidKitProduct && product.definition != null)

    private fun data(player: ServerPlayer): CompoundTag {
        val root = player.persistentData
        val persisted = root.getCompound(Player.PERSISTED_NBT_TAG)
        val history = persisted.getCompound(KEY)
        persisted.put(KEY, history)
        root.put(Player.PERSISTED_NBT_TAG, persisted)
        return history
    }

    private fun CompoundTag.lines(key: String): List<LoadoutLine> {
        val list = get(key) as? ListTag ?: return emptyList()
        return list.take(MAX_ORDERS + 1).map {
            // Older profiles only stored the IDs of purchased products.
            if (it is CompoundTag) LoadoutLine.decode(it) else LoadoutLine(it.asString)
        }
    }

    private fun List<LoadoutLine>.encode() = mapTo(ListTag()) { it.encode() }
    fun saved(player: ServerPlayer) = data(player).lines(SAVED)
    fun last(player: ServerPlayer) = data(player).lines(LAST)
    fun current(player: ServerPlayer) = data(player).lines(CURRENT)

    fun record(player: ServerPlayer, entries: List<LoadoutLine>) {
        val history = data(player)
        val orders = history.lines(CURRENT)
        // One overflow entry makes the whole receipt unavailable instead of silently buying a prefix.
        if (orders.size <= MAX_ORDERS) history.put(CURRENT, (orders + entries).take(MAX_ORDERS + 1).encode())
    }

    fun save(player: ServerPlayer, inventory: List<LoadoutLine>): Boolean {
        if (inventory.size !in 1..player.inventory.containerSize || inventory.any { it.slot == null }) return false
        val history = data(player)
        val contents = inventory.encode()
        val next = history.copy().apply { put(SAVED, contents) }
        if (!saveProfile(player, next)) return false
        history.put(SAVED, contents)
        return true
    }

    fun nextLife(player: ServerPlayer) {
        val history = data(player)
        val orders = history.get(CURRENT) as? ListTag ?: return
        history.remove(CURRENT)
        if (orders.isEmpty() || orders == history.get(LAST)) return
        history.put(LAST, orders)
        saveProfile(player, history)
    }

    // Player data survives death and reconnects. Dedicated matches also rotate disposable worlds,
    // so the two completed receipts live outside the map. The unfinished life never travels with them.
    private fun file(player: ServerPlayer) = FMLPaths.GAMEDIR.get().resolve("svoshop/loadouts")
        .resolve("${player.uuid}.dat")

    fun onLogin(player: ServerPlayer) {
        if (!player.server.isDedicatedServer) return
        try {
            val profile = NbtIo.read(file(player)) ?: return
            val history = data(player)
            for (key in listOf(SAVED, LAST)) {
                history.put(key, profile.lines(key).encode())
            }
        } catch (error: Exception) {
            logger.error("Could not read loadouts for {}", player.uuid, error)
        }
    }

    private fun saveProfile(player: ServerPlayer, history: CompoundTag): Boolean {
        if (!player.server.isDedicatedServer) return true
        return try {
            val target = file(player)
            Files.createDirectories(target.parent)
            val temp = target.resolveSibling("${target.fileName}.tmp")
            val profile = history.copy().apply { remove(CURRENT) }
            NbtIo.write(profile, temp)
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (error: Exception) {
            logger.error("Could not save loadouts for {}", player.uuid, error)
            false
        }
    }
}
