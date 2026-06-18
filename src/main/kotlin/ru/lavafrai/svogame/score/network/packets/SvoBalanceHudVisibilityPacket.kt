package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import java.util.function.Supplier

class SvoBalanceHudVisibilityPacket(val visible: Boolean) {
    companion object {
        fun encode(packet: SvoBalanceHudVisibilityPacket, buffer: FriendlyByteBuf) {
            buffer.writeBoolean(packet.visible)
        }

        fun decode(buffer: FriendlyByteBuf): SvoBalanceHudVisibilityPacket {
            return SvoBalanceHudVisibilityPacket(buffer.readBoolean())
        }

        fun handle(packet: SvoBalanceHudVisibilityPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                SvoShopClientState.balanceHudVisible = packet.visible
            }
            ctx.get().packetHandled = true
        }
    }
}
