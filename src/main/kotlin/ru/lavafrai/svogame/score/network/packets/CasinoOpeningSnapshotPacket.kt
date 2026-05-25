package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.client.CasinoOpeningClientState
import ru.lavafrai.svogame.score.shop.CasinoOpeningPhase
import ru.lavafrai.svogame.score.shop.CasinoOpeningReelItem
import ru.lavafrai.svogame.score.shop.CasinoOpeningResultDisplay
import ru.lavafrai.svogame.score.shop.CasinoOpeningSnapshot
import java.util.function.Supplier

class CasinoOpeningSnapshotPacket(val snapshot: CasinoOpeningSnapshot) {
    companion object {
        fun encode(packet: CasinoOpeningSnapshotPacket, buffer: FriendlyByteBuf) {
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
                buf.writeItem(result.icon)
                buf.writeComponent(result.name)
                buf.writeNullable(result.rarity) { inner, value -> inner.writeUtf(value) }
                buf.writeNullable(result.duplicateText) { inner, value -> inner.writeComponent(value) }
                buf.writeNullable(result.compensationText) { inner, value -> inner.writeComponent(value) }
            }
        }

        fun decode(buffer: FriendlyByteBuf): CasinoOpeningSnapshotPacket {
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
                    icon = buf.readItem(),
                    name = buf.readComponent(),
                    rarity = buf.readNullable { inner -> inner.readUtf() },
                    duplicateText = buf.readNullable { inner -> inner.readComponent() },
                    compensationText = buf.readNullable { inner -> inner.readComponent() },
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

        fun handle(packet: CasinoOpeningSnapshotPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                CasinoOpeningClientState.applySnapshot(packet.snapshot)
            }
            ctx.get().packetHandled = true
        }
    }
}
