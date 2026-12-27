package ru.lavafrai.svogame.score.network.packets

import net.minecraft.client.Minecraft
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.CasinoMenu
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import ru.lavafrai.svogame.score.shop.CasinoLootboxDetailSnapshot
import ru.lavafrai.svogame.score.shop.CasinoLootboxDropSnapshot
import ru.lavafrai.svogame.score.shop.CasinoLootboxEntrySnapshot
import ru.lavafrai.svogame.score.shop.CasinoSnapshot
import ru.lavafrai.svogame.score.shop.CasinoView

class CasinoSnapshotPacket(val snapshot: CasinoSnapshot) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<CasinoSnapshotPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "casino_snapshot"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, CasinoSnapshotPacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: CasinoSnapshotPacket, buffer: RegistryFriendlyByteBuf) {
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
                buffer.writeItem(detail.icon)
                buf.writeUtf(detail.lootboxId)
                buf.writeUtf(detail.assetKey)
                buffer.writeComponent(detail.name)
                buffer.writeComponent(detail.description)
                buf.writeInt(detail.amount)
                buf.writeInt(detail.drops.size)
                detail.drops.forEach { drop ->
                    buffer.writeItem(drop.icon)
                    buffer.writeComponent(drop.name)
                    buffer.writeComponent(drop.amountText)
                    buffer.writeComponent(drop.chanceText)
                }
            }
        }

        fun decode(buffer: RegistryFriendlyByteBuf): CasinoSnapshotPacket {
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
                    icon = buffer.readItem(),
                    lootboxId = buf.readUtf(),
                    assetKey = buf.readUtf(),
                    name = buffer.readComponent(),
                    description = buffer.readComponent(),
                    amount = buf.readInt(),
                    drops = buildList {
                        repeat(buf.readInt()) {
                            add(
                                CasinoLootboxDropSnapshot(
                                    icon = buffer.readItem(),
                                    name = buffer.readComponent(),
                                    amountText = buffer.readComponent(),
                                    chanceText = buffer.readComponent(),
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

        fun handle(packet: CasinoSnapshotPacket, ctx: IPayloadContext) {
            SvoShopClientState.latestCasinoSnapshot = packet.snapshot
            val menu = Minecraft.getInstance().player?.containerMenu as? CasinoMenu ?: return
            menu.applySnapshot(packet.snapshot)
        }
    }
}
