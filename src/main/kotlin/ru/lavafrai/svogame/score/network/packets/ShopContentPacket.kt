package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.item.ItemStack
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopTab
import java.util.function.Supplier

class ShopContentPacket(val tabs: List<ShopTab>) {

    companion object {
        fun encode(msg: ShopContentPacket, buffer: FriendlyByteBuf) {
            buffer.writeInt(msg.tabs.size)
            msg.tabs.forEach { tab ->
                buffer.writeItem(tab.icon)
                buffer.writeComponent(tab.name)
                // Write items
                buffer.writeInt(tab.items.size)
                tab.items.forEach { item ->
                    buffer.writeItem(item)
                }
            }
        }

        fun decode(buffer: FriendlyByteBuf): ShopContentPacket {
            val size = buffer.readInt()
            val tabs = ArrayList<ShopTab>(size)
            for (i in 0 until size) {
                val icon = buffer.readItem()
                val name = buffer.readComponent()
                // Read items
                val itemsSize = buffer.readInt()
                val items = ArrayList<ItemStack>(itemsSize)
                for (j in 0 until itemsSize) {
                    items.add(buffer.readItem())
                }
                tabs.add(ShopTab(icon, name, listOf(), items))
            }
            return ShopContentPacket(tabs)
        }

        fun handle(msg: ShopContentPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                ShopConfigManager.setTabs(msg.tabs)
            }
            ctx.get().packetHandled = true
        }
    }
}
