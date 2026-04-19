package ru.lavafrai.svogame.score.network.packets

import net.minecraft.core.BlockPos
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.client.CasinoOpeningClientState
import java.util.function.Supplier

class CasinoOpeningClearPacket(
    val dimension: ResourceLocation,
    val pos: BlockPos,
) {
    companion object {
        fun encode(packet: CasinoOpeningClearPacket, buffer: FriendlyByteBuf) {
            buffer.writeResourceLocation(packet.dimension)
            buffer.writeBlockPos(packet.pos)
        }

        fun decode(buffer: FriendlyByteBuf): CasinoOpeningClearPacket {
            return CasinoOpeningClearPacket(buffer.readResourceLocation(), buffer.readBlockPos())
        }

        fun handle(packet: CasinoOpeningClearPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                CasinoOpeningClientState.clear(packet.dimension, packet.pos)
            }
            ctx.get().packetHandled = true
        }
    }
}
