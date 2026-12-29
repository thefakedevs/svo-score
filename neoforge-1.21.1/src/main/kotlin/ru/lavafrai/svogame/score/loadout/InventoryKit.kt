package ru.lavafrai.svogame.score.loadout

import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import ru.lavafrai.svogame.score.shop.S3KitSlot
import ru.lavafrai.svogame.score.shop.S3KitStorageService.equipmentSlot

/** Slots 0–35 are the hotbar and backpack, 36–39 armour, 40 the offhand. */
internal data class LoadoutStack(val slot: Int?, val item: ItemStack)

internal fun S3KitSlot.inventoryIndex() = when (this) {
    is S3KitSlot.Hotbar -> index
    is S3KitSlot.Inventory -> Inventory.getSelectionSize() + index
    is S3KitSlot.Armor -> Inventory.INVENTORY_SIZE + slot.equipmentSlot().index
}

internal fun equipmentAt(slot: Int): EquipmentSlot? = when (slot) {
    Inventory.SLOT_OFFHAND -> EquipmentSlot.OFFHAND
    Inventory.INVENTORY_SIZE -> EquipmentSlot.FEET
    Inventory.INVENTORY_SIZE + 1 -> EquipmentSlot.LEGS
    Inventory.INVENTORY_SIZE + 2 -> EquipmentSlot.CHEST
    Inventory.INVENTORY_SIZE + 3 -> EquipmentSlot.HEAD
    else -> null
}

internal data class InventoryKit(val lines: List<LoadoutLine>, val skipped: Boolean)

/** A TaCZ item type alone does not distinguish an AK from a pistol or two kinds of ammo. */
internal fun itemKey(stack: ItemStack): String {
    val item = BuiltInRegistries.ITEM.getKey(stack.item).toString()
    val key = when (item) {
        "tacz:modern_kinetic_gun" -> "GunId"
        "tacz:attachment" -> "AttachmentId"
        "tacz:ammo" -> "AmmoId"
        else -> return item
    }
    return item + "/" + stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getString(key)
}

internal val mountSlots = setOf("AttachmentSCOPE", "AttachmentMUZZLE", "AttachmentSTOCK",
    "AttachmentGRIP", "AttachmentLASER", "AttachmentEXTENDED_MAG")

/** Read only attachment identities. Never persist a player's NBT, container contents or item names. */
internal fun mountsOf(stack: ItemStack): Map<String, String> {
    val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag() ?: return emptyMap()
    return buildMap {
        for (slot in mountSlots) {
            val attachment = tag.getCompound(slot)
            if (attachment.getString("id") != "tacz:attachment") continue
            val data = attachment.getCompound("components").getCompound("minecraft:custom_data")
            val id = data.getString("AttachmentId").ifEmpty { attachment.getCompound("tag").getString("AttachmentId") }
            if (id.isNotEmpty()) put(slot, "tacz:attachment/$id")
        }
    }
}

internal fun ItemStack.fitMounts(player: ServerPlayer, mounts: Map<String, ItemStack>) {
    if (mounts.isEmpty()) return
    CustomData.update(DataComponents.CUSTOM_DATA, this) { data ->
        for ((slot, stack) in mounts) {
            if (stack.isEmpty) data.remove(slot)
            else data.put(slot, stack.copyWithCount(1).save(player.registryAccess()))
        }
    }
}
