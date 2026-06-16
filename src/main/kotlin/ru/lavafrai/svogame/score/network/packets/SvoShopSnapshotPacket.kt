package ru.lavafrai.svogame.score.network.packets

import net.minecraft.client.Minecraft
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import ru.lavafrai.svogame.score.economy.ShopTabPlacement
import ru.lavafrai.svogame.score.shop.SvoShopEntrySnapshot
import ru.lavafrai.svogame.score.shop.SvoShopSnapshot
import ru.lavafrai.svogame.score.shop.SvoShopTabSnapshot
import java.util.function.Supplier

class SvoShopSnapshotPacket(val snapshot: SvoShopSnapshot) {
    companion object {
        fun encode(packet: SvoShopSnapshotPacket, buffer: FriendlyByteBuf) {
            buffer.writeBoolean(packet.snapshot.loading)
            buffer.writeLong(packet.snapshot.version)
            buffer.writeInt(packet.snapshot.selectedTab)
            buffer.writeInt(packet.snapshot.selectedPage)
            buffer.writeInt(packet.snapshot.balance)
            buffer.writeInt(packet.snapshot.tabs.size)
            packet.snapshot.tabs.forEach { tab ->
                buffer.writeUtf(tab.id)
                buffer.writeComponent(tab.name)
                buffer.writeItem(tab.icon)
                buffer.writeInt(tab.totalEntries)
                buffer.writeEnum(tab.placement)
            }
            buffer.writeInt(packet.snapshot.pageEntries.size)
            packet.snapshot.pageEntries.forEach { entry ->
                buffer.writeItem(entry.icon)
                buffer.writeNullable(entry.countText) { buf, value -> buf.writeUtf(value) }
            }
        }

        fun decode(buffer: FriendlyByteBuf): SvoShopSnapshotPacket {
            val loading = buffer.readBoolean()
            val version = buffer.readLong()
            val selectedTab = buffer.readInt()
            val selectedPage = buffer.readInt()
            val balance = buffer.readInt()
            val tabs = buildList {
                repeat(buffer.readInt()) {
                    add(
                        SvoShopTabSnapshot(
                            id = buffer.readUtf(),
                            name = buffer.readComponent(),
                            icon = buffer.readItem(),
                            totalEntries = buffer.readInt(),
                            placement = buffer.readEnum(ShopTabPlacement::class.java),
                        )
                    )
                }
            }
            val pageEntries = buildList {
                repeat(buffer.readInt()) {
                    add(
                        SvoShopEntrySnapshot(
                            icon = buffer.readItem(),
                            countText = buffer.readNullable { buf -> buf.readUtf() },
                        )
                    )
                }
            }
            return SvoShopSnapshotPacket(
                SvoShopSnapshot(
                    loading = loading,
                    version = version,
                    selectedTab = selectedTab,
                    selectedPage = selectedPage,
                    balance = balance,
                    tabs = tabs,
                    pageEntries = pageEntries,
                )
            )
        }

        fun handle(packet: SvoShopSnapshotPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                SvoShopClientState.latestBalance = packet.snapshot.balance
                SvoShopClientState.latestSnapshot = packet.snapshot
                val menu = Minecraft.getInstance().player?.containerMenu as? SvoShopMenu ?: return@enqueueWork
                menu.applySnapshot(packet.snapshot)
            }
            ctx.get().packetHandled = true
        }
    }
}
