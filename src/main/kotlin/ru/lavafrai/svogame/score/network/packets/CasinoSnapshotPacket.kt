package ru.lavafrai.svogame.score.network.packets

import net.minecraft.client.Minecraft
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.CasinoMenu
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import ru.lavafrai.svogame.score.shop.CasinoLootboxDetailSnapshot
import ru.lavafrai.svogame.score.shop.CasinoLootboxDropSnapshot
import ru.lavafrai.svogame.score.shop.CasinoLootboxEntrySnapshot
import ru.lavafrai.svogame.score.shop.CasinoSnapshot
import ru.lavafrai.svogame.score.shop.CasinoView
import java.util.function.Supplier

class CasinoSnapshotPacket(val snapshot: CasinoSnapshot) {
    companion object {
        fun encode(packet: CasinoSnapshotPacket, buffer: FriendlyByteBuf) {
            buffer.writeBoolean(packet.snapshot.loading)
            buffer.writeLong(packet.snapshot.version)
            buffer.writeEnum(packet.snapshot.view)
            buffer.writeInt(packet.snapshot.selectedPage)
            buffer.writeInt(packet.snapshot.totalEntries)
            buffer.writeInt(packet.snapshot.pageEntries.size)
            packet.snapshot.pageEntries.forEach { entry ->
                buffer.writeItem(entry.icon)
                buffer.writeUtf(entry.lootboxId)
                buffer.writeUtf(entry.assetKey)
                buffer.writeComponent(entry.name)
                buffer.writeInt(entry.amount)
                buffer.writeBoolean(entry.isOpenable)
                buffer.writeNullable(entry.countText) { buf, value -> buf.writeUtf(value) }
            }
            buffer.writeNullable(packet.snapshot.detail) { buf, detail ->
                buf.writeItem(detail.icon)
                buf.writeUtf(detail.lootboxId)
                buf.writeUtf(detail.assetKey)
                buf.writeComponent(detail.name)
                buf.writeComponent(detail.description)
                buf.writeInt(detail.amount)
                buf.writeInt(detail.drops.size)
                detail.drops.forEach { drop ->
                    buf.writeItem(drop.icon)
                    buf.writeComponent(drop.name)
                    buf.writeComponent(drop.amountText)
                    buf.writeComponent(drop.chanceText)
                }
            }
        }

        fun decode(buffer: FriendlyByteBuf): CasinoSnapshotPacket {
            val loading = buffer.readBoolean()
            val version = buffer.readLong()
            val view = buffer.readEnum(CasinoView::class.java)
            val selectedPage = buffer.readInt()
            val totalEntries = buffer.readInt()
            val pageEntries = buildList {
                repeat(buffer.readInt()) {
                    add(
                        CasinoLootboxEntrySnapshot(
                            icon = buffer.readItem(),
                            lootboxId = buffer.readUtf(),
                            assetKey = buffer.readUtf(),
                            name = buffer.readComponent(),
                            amount = buffer.readInt(),
                            isOpenable = buffer.readBoolean(),
                            countText = buffer.readNullable { buf -> buf.readUtf() },
                        )
                    )
                }
            }
            val detail = buffer.readNullable { buf ->
                CasinoLootboxDetailSnapshot(
                    icon = buf.readItem(),
                    lootboxId = buf.readUtf(),
                    assetKey = buf.readUtf(),
                    name = buf.readComponent(),
                    description = buf.readComponent(),
                    amount = buf.readInt(),
                    drops = buildList {
                        repeat(buf.readInt()) {
                            add(
                                CasinoLootboxDropSnapshot(
                                    icon = buf.readItem(),
                                    name = buf.readComponent(),
                                    amountText = buf.readComponent(),
                                    chanceText = buf.readComponent(),
                                )
                            )
                        }
                    },
                )
            }
            return CasinoSnapshotPacket(
                CasinoSnapshot(
                    loading = loading,
                    version = version,
                    view = view,
                    selectedPage = selectedPage,
                    totalEntries = totalEntries,
                    pageEntries = pageEntries,
                    detail = detail,
                )
            )
        }

        fun handle(packet: CasinoSnapshotPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                SvoShopClientState.latestCasinoSnapshot = packet.snapshot
                val menu = Minecraft.getInstance().player?.containerMenu as? CasinoMenu ?: return@enqueueWork
                menu.applySnapshot(packet.snapshot)
            }
            ctx.get().packetHandled = true
        }
    }
}
