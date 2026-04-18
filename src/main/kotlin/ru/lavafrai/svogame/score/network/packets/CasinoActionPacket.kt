package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.CasinoMenu
import java.util.function.Supplier

class CasinoActionPacket(
    private val action: Int,
    private val pageIndex: Int,
    private val slotIndex: Int,
) {
    companion object {
        const val PAGE = 0
        const val BACK = 1
        const val OPEN = 2

        fun encode(packet: CasinoActionPacket, buffer: FriendlyByteBuf) {
            buffer.writeInt(packet.action)
            buffer.writeInt(packet.pageIndex)
            buffer.writeInt(packet.slotIndex)
        }

        fun decode(buffer: FriendlyByteBuf): CasinoActionPacket {
            return CasinoActionPacket(buffer.readInt(), buffer.readInt(), buffer.readInt())
        }

        fun handle(packet: CasinoActionPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                val menu = ctx.get().sender?.containerMenu as? CasinoMenu ?: return@enqueueWork
                when (packet.action) {
                    PAGE -> menu.handlePageAction(packet.pageIndex)
                    BACK -> menu.handleBackAction()
                    OPEN -> menu.handleOpenAction()
                }
            }
            ctx.get().packetHandled = true
        }
    }
}
