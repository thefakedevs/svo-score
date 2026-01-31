package ru.lavafrai.svogame.score.network.packets

import net.minecraft.client.Minecraft
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.SvoShopScreen
import java.util.function.Supplier

/**
 * Пакет для синхронизации состояния магазина (вкладка и страница) от сервера к клиенту.
 */
class ShopStatePacket(
    val tabIndex: Int,
    val pageIndex: Int
) {
    companion object {
        fun encode(packet: ShopStatePacket, buffer: FriendlyByteBuf) {
            buffer.writeInt(packet.tabIndex)
            buffer.writeInt(packet.pageIndex)
        }

        fun decode(buffer: FriendlyByteBuf): ShopStatePacket {
            return ShopStatePacket(
                buffer.readInt(),
                buffer.readInt()
            )
        }

        fun handle(packet: ShopStatePacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                val minecraft = Minecraft.getInstance()
                val screen = minecraft.screen

                if (screen is SvoShopScreen) {
                    screen.updateShopState(packet.tabIndex, packet.pageIndex)
                }
            }
            ctx.get().packetHandled = true
        }
    }
}
