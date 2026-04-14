package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import java.util.function.Supplier

class SvoShopActionPacket(
    private val tabIndex: Int,
    private val pageIndex: Int,
) {
    companion object {
        fun encode(packet: SvoShopActionPacket, buffer: FriendlyByteBuf) {
            buffer.writeInt(packet.tabIndex)
            buffer.writeInt(packet.pageIndex)
        }

        fun decode(buffer: FriendlyByteBuf): SvoShopActionPacket {
            return SvoShopActionPacket(buffer.readInt(), buffer.readInt())
        }

        fun handle(packet: SvoShopActionPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                val menu = ctx.get().sender?.containerMenu as? SvoShopMenu ?: return@enqueueWork
                menu.handleViewAction(packet.tabIndex, packet.pageIndex)
            }
            ctx.get().packetHandled = true
        }
    }
}
