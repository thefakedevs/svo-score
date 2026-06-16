package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import java.util.function.Supplier

class SvoBalancePacket(val balance: Int) {
    companion object {
        fun encode(packet: SvoBalancePacket, buffer: FriendlyByteBuf) {
            buffer.writeInt(packet.balance)
        }

        fun decode(buffer: FriendlyByteBuf): SvoBalancePacket {
            return SvoBalancePacket(buffer.readInt())
        }

        fun handle(packet: SvoBalancePacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                SvoShopClientState.latestBalance = packet.balance
            }
            ctx.get().packetHandled = true
        }
    }
}
