package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import java.util.function.Supplier

class ShopActionPacket(val tabIndex: Int, val pageIndex: Int) {

    companion object {
        fun encode(msg: ShopActionPacket, buffer: FriendlyByteBuf) {
            buffer.writeInt(msg.tabIndex)
            buffer.writeInt(msg.pageIndex)
        }

        fun decode(buffer: FriendlyByteBuf): ShopActionPacket {
            return ShopActionPacket(buffer.readInt(), buffer.readInt())
        }

        fun handle(msg: ShopActionPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                val player = ctx.get().sender
                if (player != null) {
                    val container = player.containerMenu
                    if (container is SvoShopMenu) {
                        container.handleClientAction(msg.tabIndex, msg.pageIndex)
                    }
                }
            }
            ctx.get().packetHandled = true
        }
    }
}

