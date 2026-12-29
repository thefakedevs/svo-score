package ru.lavafrai.svogame.score.loadout

import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import ru.lavafrai.svogame.score.economy.LifePurchaseLimits
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopProduct
import ru.lavafrai.svogame.score.economy.ShopProductAction
import ru.lavafrai.svogame.score.economy.ShopTab
import ru.lavafrai.svogame.score.shop.S3KitStorageService

internal data class LoadoutOrder(
    val offer: LoadoutOffer,
    val products: List<ShopProduct> = emptyList(),
    val stacks: List<LoadoutStack> = emptyList(),
    val lines: List<LoadoutLine> = emptyList(),
) {
    fun sameDelivery(other: LoadoutOrder): Boolean {
        if (stacks.isEmpty() || stacks.size != other.stacks.size || offer.price != other.offer.price) return false
        val sorted = other.stacks.sortedBy { it.slot }
        return stacks.sortedBy { it.slot }.withIndex().all { (i, stack) ->
            stack.slot == sorted[i].slot && ItemStack.matches(stack.item, sorted[i].item)
        }
    }
}

/** Index local products once per catalogue revision. Only the server thread resolves an order. */
internal class LoadoutCatalog private constructor(tabs: List<ShopTab>) {
    private class Entry(val tab: ShopTab, val product: ShopProduct) {
        fun allowed(player: ServerPlayer) = ShopConfigManager.checkFilters(player, tab.filters) &&
            ShopConfigManager.checkFilters(player, product.filters)

        val stacks by lazy(LazyThreadSafetyMode.NONE) {
            when (product) {
                is ShopProduct.ItemProduct -> listOf(LoadoutStack(null, product.grantItemStack))
                is ShopProduct.PaidKitProduct -> S3KitStorageService.prepareKit(checkNotNull(product.definition))
                    .map { LoadoutStack(it.first.inventoryIndex(), it.second) }
                else -> error("Not a repeatable product")
            }
        }
        val price get() = (product.action() as ShopProductAction.Purchase).price
    }

    private val entries = tabs.flatMap { tab ->
        tab.products.filter(LoadoutHistory::supports).map { Entry(tab, it) }
    }
    private val byId = entries.groupBy { it.product.id }
    private val byItem = entries.filter { it.product is ShopProduct.ItemProduct }.groupBy { itemKey(it.stacks.single().item) }
    private val kits = entries.filter { it.product is ShopProduct.PaidKitProduct }
    private fun item(player: ServerPlayer, key: String) = byItem[key]?.singleOrNull { it.allowed(player) }
    private fun product(player: ServerPlayer, id: String) = byId[id]?.singleOrNull { it.allowed(player) }

    /** Save what is in the inventory now, including purchases moved to another slot or picked up. */
    fun capture(player: ServerPlayer): InventoryKit {
        val inventory = player.inventory
        val lines = mutableListOf<LoadoutLine>()
        var skipped = false
        for (slot in 0 until inventory.containerSize) {
            val stack = inventory.getItem(slot)
            if (stack.isEmpty) continue
            val key = itemKey(stack)
            val entry = item(player, key)
            if (entry == null || stack.count !in 1..entry.stacks.single().item.maxStackSize) {
                skipped = true
                continue
            }
            val mounts = mutableMapOf<String, String>()
            if (key.startsWith(GUN)) {
                val installed = mountsOf(stack)
                val standard = mountsOf(entry.stacks.single().item)
                for (socket in installed.keys + standard.keys) {
                    val part = installed[socket]
                    if (part == standard[socket]) continue
                    // An empty ID records a removed factory part.
                    val replacement = part?.let { item(player, it) }
                    if (part != null && replacement == null) skipped = true
                    if (replacement != null || socket in standard)
                        mounts[socket] = replacement?.product?.id.orEmpty()
                }
            }
            lines += LoadoutLine(entry.product.id, slot, stack.count, mounts)
        }
        return InventoryKit(lines, skipped)
    }

    /** Match a complete set for pricing only. The actual delivery always uses the captured slots. */
    private data class Variant(val key: String, val mounts: Map<String, String>)
    private fun variant(stack: ItemStack): Variant {
        val key = itemKey(stack)
        return Variant(key, if (key.startsWith(GUN)) mountsOf(stack) else emptyMap())
    }
    private val kitsByContents by lazy(LazyThreadSafetyMode.NONE) {
        kits.map { kit ->
            kit to kit.stacks.groupBy { variant(it.item) }.mapValues { (_, parts) -> parts.sumOf { it.item.count } }
        }.sortedByDescending { it.second.size }
    }

    private class Bill {
        val products = mutableListOf<ShopProduct>()
        var price = 0L
        fun add(entry: Entry, count: Int = 1, pack: Int = 1) {
            if (count == 0) return
            price += (entry.price.toLong() * count + pack - 1) / pack
            products += entry.product
            // Prevent partial stacks or split stacks from bypassing a per-life restriction.
            if (entry.product.oncePerLife && count > pack) products += entry.product
        }
    }

    private fun priceInventory(player: ServerPlayer, stacks: List<LoadoutStack>, bill: Bill): Boolean {
        if (stacks.isEmpty()) return true
        val remaining = stacks.groupBy { variant(it.item) }.mapValuesTo(linkedMapOf()) { (_, v) -> v.sumOf { it.item.count } }
        for ((kit, needs) in kitsByContents) {
            if (!kit.allowed(player) || needs.isEmpty()) continue
            val sets = needs.minOf { (key, n) -> (remaining[key] ?: 0) / n }
            if (sets == 0) continue
            val count = if (kit.product.oncePerLife) 1 else sets
            bill.add(kit, count)
            for ((key, n) in needs) remaining[key] = remaining.getValue(key) - n * count
        }
        // Combine split stacks before rounding the price of an incomplete pack.
        val units = mutableMapOf<Entry, Int>()
        for ((variant, count) in remaining) {
            if (count == 0) continue
            val base = item(player, variant.key) ?: return false
            units.merge(base, count, Int::plus)
            if (variant.mounts.isEmpty()) continue
            val standard = mountsOf(base.stacks.single().item)
            for ((socket, key) in variant.mounts) {
                if (standard[socket] != key) units.merge(item(player, key) ?: return false, count, Int::plus)
            }
        }
        units.forEach { (entry, n) -> bill.add(entry, n, entry.stacks.single().item.count) }
        return true
    }

    private fun restore(player: ServerPlayer, entry: Entry, line: LoadoutLine): LoadoutStack? {
        val base = (entry.product as? ShopProduct.ItemProduct)?.grantItemStack ?: return null
        val slot = line.slot ?: return null
        if (slot !in 0 until player.inventory.containerSize || line.count !in 1..base.maxStackSize) return null
        val stack = base.copyWithCount(line.count)
        if (line.mounts.isNotEmpty()) {
            if (!itemKey(base).startsWith(GUN)) return null
            val mounts = line.mounts.mapValues { (socket, id) ->
                if (socket !in mountSlots) return null
                if (id.isEmpty()) return@mapValues ItemStack.EMPTY
                val part = (product(player, id)?.product as? ShopProduct.ItemProduct)?.grantItemStack ?: return null
                if (!itemKey(part).startsWith("tacz:attachment/")) return null
                part
            }
            stack.fitMounts(player, mounts)
        }
        return LoadoutStack(slot, stack)
    }

    fun resolve(player: ServerPlayer, lines: List<LoadoutLine>, forSave: Boolean = false): LoadoutOrder {
        fun denied(status: LoadoutStatus) = LoadoutOrder(LoadoutOffer(status))
        if (lines.isEmpty()) return denied(LoadoutStatus.EMPTY)
        if (lines.size > LoadoutHistory.MAX_ORDERS) return denied(LoadoutStatus.TOO_LARGE)
        val bill = Bill()
        val stacks = mutableListOf<LoadoutStack>()
        val inventory = mutableListOf<LoadoutStack>()
        for (line in lines) {
            val entry = product(player, line.id) ?: return denied(LoadoutStatus.MISSING)
            if (line.slot == null) {
                bill.add(entry)
                stacks += entry.stacks
            } else {
                val part = restore(player, entry, line) ?: return denied(LoadoutStatus.MISSING)
                inventory += part
                stacks += part
            }
        }
        if (!priceInventory(player, inventory, bill)) return denied(LoadoutStatus.MISSING)
        if (bill.price !in 0L..Int.MAX_VALUE.toLong()) return denied(LoadoutStatus.TOO_LARGE)
        val limited = bill.products.filter { it.oncePerLife }
        val blocked = !forSave && (limited.any { LifePurchaseLimits.claimed(player, it) } ||
            limited.distinctBy { it.id }.size != limited.size)
        val status = if (blocked) LoadoutStatus.CLAIMED else LoadoutStatus.READY
        val offer = describe(player, stacks, bill, status)
        return LoadoutOrder(offer, bill.products, stacks, lines)
    }

    private class Highlight(val name: String, val priority: Int, var count: Int = 0)

    private fun describe(player: ServerPlayer, stacks: List<LoadoutStack>, bill: Bill, status: LoadoutStatus): LoadoutOffer {
        // Vanilla indices already put the hotbar first. Loose shop purchases have no preferred slot.
        val ordered = stacks.sortedBy { it.slot ?: Int.MAX_VALUE }
        val highlights = linkedMapOf<String, Highlight>()
        var weapon = ""
        for ((_, stack) in ordered) {
            val key = itemKey(stack)
            val match = item(player, key)
            val gun = key.startsWith(GUN) || match?.tab?.id == "guns" || key in LAUNCHERS
            val title = (match?.product?.display?.title ?: stack.hoverName).string.substringBeforeLast(" × ")
            val primary = gun && weapon.isEmpty()
            if (primary) weapon = title
            val priority = when {
                primary -> 0
                gun -> 1
                match?.tab?.id == "ordnance" || match?.tab?.id == "drones" -> 2
                match?.product?.id == "medical_kit" || match?.tab?.id == "mods" -> 3
                else -> 4
            }
            val detail = if (primary) bill.products.filterIsInstance<ShopProduct.PaidKitProduct>()
                .firstOrNull { itemKey(it.display.icon) == key }?.display?.description?.firstOrNull()?.string else null
            val hint = highlights.getOrPut(key) { Highlight(detail ?: title, priority) }
            hint.count += stack.count
        }
        val important = highlights.values.filter { it.priority < 4 }
        val shown = (if (highlights.size <= 4 || important.isEmpty()) highlights.values else important)
            .sortedBy { it.priority }.take(4)
        return LoadoutOffer(status, bill.price.toInt(),
            shown.map { Component.literal(if (it.count > 1) "${it.name} × ${it.count}" else it.name) },
            highlights.size - shown.size, weapon)
    }

    companion object {
        private const val GUN = "tacz:modern_kinetic_gun/"
        private val LAUNCHERS = setOf("superbwarfare:m_79", "superbwarfare:rpg", "superbwarfare:igla_9k38", "superbwarfare:javelin")
        private var cached: LoadoutCatalog? = null
        private var revision = -1L
        fun get(): LoadoutCatalog {
            if (revision != ShopConfigManager.catalogRevision) {
                cached = LoadoutCatalog(ShopConfigManager.getConfiguredTabs())
                revision = ShopConfigManager.catalogRevision
            }
            return checkNotNull(cached)
        }
    }
}
