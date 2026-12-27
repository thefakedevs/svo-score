package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.client.CasinoOpeningClientState
import ru.lavafrai.svogame.score.shop.CasinoOpeningPhase
import ru.lavafrai.svogame.score.shop.CasinoOpeningReelItem
import ru.lavafrai.svogame.score.shop.CasinoOpeningResultDisplay
import ru.lavafrai.svogame.score.shop.CasinoOpeningSnapshot

class CasinoOpeningSnapshotPacket(val snapshot: CasinoOpeningSnapshot) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<CasinoOpeningSnapshotPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "casino_opening_snapshot"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, CasinoOpeningSnapshotPacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: CasinoOpeningSnapshotPacket, buffer: RegistryFriendlyByteBuf) {
            val snapshot = packet.snapshot
            buffer.writeResourceLocation(snapshot.dimension)
            buffer.writeBlockPos(snapshot.pos)
            buffer.writeLong(snapshot.version)
            buffer.writeEnum(snapshot.phase)
            buffer.writeComponent(snapshot.openerName)
            buffer.writeLong(snapshot.serverTimeMillis)
            buffer.writeLong(snapshot.startedAtMillis)
            buffer.writeLong(snapshot.resultAtMillis)
            buffer.writeLong(snapshot.revealAtMillis)
            buffer.writeLong(snapshot.stopDurationMillis)
            buffer.writeLong(snapshot.fadeAtMillis)
            buffer.writeLong(snapshot.endsAtMillis)
            buffer.writeInt(snapshot.reelItems.size)
            snapshot.reelItems.forEach { item ->
                buffer.writeItem(item.icon)
                buffer.writeComponent(item.name)
                buffer.writeNullable(item.rarity) { inner, value -> inner.writeUtf(value) }
                buffer.writeNullable(item.amount) { inner, value -> inner.writeInt(value) }
            }
            buffer.writeInt(snapshot.winnerIndex)
            buffer.writeNullable(snapshot.result) { buf, result ->
                buffer.writeItem(result.icon)
                buffer.writeComponent(result.name)
                buf.writeNullable(result.rarity) { inner, value -> inner.writeUtf(value) }
                buf.writeNullable(result.duplicateText) { _, value -> buffer.writeComponent(value) }
                buf.writeNullable(result.compensationText) { _, value -> buffer.writeComponent(value) }
            }
        }

        fun decode(buffer: RegistryFriendlyByteBuf): CasinoOpeningSnapshotPacket {
            val dimension = buffer.readResourceLocation()
            val pos = buffer.readBlockPos()
            val version = buffer.readLong()
            val phase = buffer.readEnum(CasinoOpeningPhase::class.java)
            val openerName = buffer.readComponent()
            val serverTimeMillis = buffer.readLong()
            val startedAtMillis = buffer.readLong()
            val resultAtMillis = buffer.readLong()
            val revealAtMillis = buffer.readLong()
            val stopDurationMillis = buffer.readLong()
            val fadeAtMillis = buffer.readLong()
            val endsAtMillis = buffer.readLong()
            val reelItems = buildList {
                repeat(buffer.readInt()) {
                    add(
                        CasinoOpeningReelItem(
                            icon = buffer.readItem(),
                            name = buffer.readComponent(),
                            rarity = buffer.readNullable { inner -> inner.readUtf() },
                            amount = buffer.readNullable { inner -> inner.readInt() },
                        )
                    )
                }
            }
            val winnerIndex = buffer.readInt()
            val result = buffer.readNullable { buf ->
                CasinoOpeningResultDisplay(
                    icon = buffer.readItem(),
                    name = buffer.readComponent(),
                    rarity = buf.readNullable { inner -> inner.readUtf() },
                    duplicateText = buf.readNullable { _ -> buffer.readComponent() },
                    compensationText = buf.readNullable { _ -> buffer.readComponent() },
                )
            }
            return CasinoOpeningSnapshotPacket(
                CasinoOpeningSnapshot(
                    dimension = dimension,
                    pos = pos,
                    version = version,
                    phase = phase,
                    openerName = openerName,
                    serverTimeMillis = serverTimeMillis,
                    startedAtMillis = startedAtMillis,
                    resultAtMillis = resultAtMillis,
                    revealAtMillis = revealAtMillis,
                    stopDurationMillis = stopDurationMillis,
                    fadeAtMillis = fadeAtMillis,
                    endsAtMillis = endsAtMillis,
                    reelItems = reelItems,
                    winnerIndex = winnerIndex,
                    result = result,
                )
            )
        }

        fun handle(packet: CasinoOpeningSnapshotPacket, ctx: IPayloadContext) {
            CasinoOpeningClientState.applySnapshot(packet.snapshot)
        }
    }
}
