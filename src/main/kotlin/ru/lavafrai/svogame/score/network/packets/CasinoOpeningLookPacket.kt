package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.phys.Vec3
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.client.CasinoOpeningLookController
import java.util.function.Supplier

class CasinoOpeningLookPacket(
    val target: Vec3,
) {
    companion object {
        fun encode(packet: CasinoOpeningLookPacket, buffer: FriendlyByteBuf) {
            buffer.writeDouble(packet.target.x)
            buffer.writeDouble(packet.target.y)
            buffer.writeDouble(packet.target.z)
        }

        fun decode(buffer: FriendlyByteBuf): CasinoOpeningLookPacket {
            return CasinoOpeningLookPacket(
                target = Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
            )
        }

        fun handle(packet: CasinoOpeningLookPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                CasinoOpeningLookController.lookAt(packet.target)
            }
            ctx.get().packetHandled = true
        }
    }
}
