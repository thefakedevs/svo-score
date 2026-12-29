package ru.lavafrai.svogame.score.network.packets

import net.minecraft.client.Minecraft
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import ru.lavafrai.svogame.score.economy.ShopTabPlacement
import ru.lavafrai.svogame.score.shop.SvoShopEntrySnapshot
import ru.lavafrai.svogame.score.shop.SvoShopSnapshot
import ru.lavafrai.svogame.score.shop.SvoShopTabSnapshot

class SvoShopSnapshotPacket(val snapshot: SvoShopSnapshot) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SvoShopSnapshotPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "svo_shop_snapshot"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SvoShopSnapshotPacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: SvoShopSnapshotPacket, buffer: RegistryFriendlyByteBuf) {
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
            buffer.writeBoolean(packet.snapshot.loadouts != null)
            packet.snapshot.loadouts?.let { buffer.writeLoadouts(it) }
        }

        fun decode(buffer: RegistryFriendlyByteBuf): SvoShopSnapshotPacket {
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
                    loadouts = if (buffer.readBoolean()) buffer.readLoadouts() else null,
                )
            )
        }

        fun handle(packet: SvoShopSnapshotPacket, ctx: IPayloadContext) {
            // The async catalogue can be older than a just-received balance packet.
            if (!packet.snapshot.loading && SvoShopClientState.latestBalance == null)
                SvoShopClientState.latestBalance = packet.snapshot.balance
            SvoShopClientState.latestSnapshot = packet.snapshot
            val menu = Minecraft.getInstance().player?.containerMenu as? SvoShopMenu ?: return
            menu.applySnapshot(packet.snapshot)
        }
    }
}
