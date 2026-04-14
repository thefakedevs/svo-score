package ru.lavafrai.svogame.score.network.packets

import com.mojang.logging.LogUtils
import net.minecraft.client.Minecraft
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import ru.lavafrai.svogame.score.shop.SvoShopEntrySnapshot
import ru.lavafrai.svogame.score.shop.SvoShopSnapshot
import ru.lavafrai.svogame.score.shop.SvoShopTabSnapshot
import java.util.function.Supplier

class SvoShopSnapshotPacket(val snapshot: SvoShopSnapshot) {
    companion object {
        private val logger = LogUtils.getLogger()

        fun encode(packet: SvoShopSnapshotPacket, buffer: FriendlyByteBuf) {
            logger.info(
                "Encoding SvoShop snapshot: version={}, loading={}, entries={}",
                packet.snapshot.version,
                packet.snapshot.loading,
                summarizeEntries(packet.snapshot)
            )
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
            val packet = SvoShopSnapshotPacket(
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
            logger.info(
                "Decoded SvoShop snapshot on client: version={}, loading={}, entries={}",
                packet.snapshot.version,
                packet.snapshot.loading,
                summarizeEntries(packet.snapshot)
            )
            return packet
        }

        fun handle(packet: SvoShopSnapshotPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                SvoShopClientState.latestSnapshot = packet.snapshot
                logger.info(
                    "Handling SvoShop snapshot on client: version={}, loading={}, entries={}",
                    packet.snapshot.version,
                    packet.snapshot.loading,
                    summarizeEntries(packet.snapshot)
                )
                val menu = Minecraft.getInstance().player?.containerMenu as? SvoShopMenu ?: return@enqueueWork
                menu.applySnapshot(packet.snapshot)
            }
            ctx.get().packetHandled = true
        }

        private fun summarizeEntries(snapshot: SvoShopSnapshot): String {
            return snapshot.pageEntries
                .take(6)
                .joinToString(prefix = "[", postfix = if (snapshot.pageEntries.size > 6) ", ...]" else "]") { entry ->
                    val itemId = entry.icon.item.toString()
                    val itemCount = entry.icon.count
                    val customCount = entry.countText ?: "-"
                    "$itemId x$itemCount badge=$customCount empty=${entry.icon.isEmpty}"
                }
        }
    }
}
