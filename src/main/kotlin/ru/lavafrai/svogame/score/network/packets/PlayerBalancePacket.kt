package ru.lavafrai.svogame.score.network.packets

import net.minecraft.client.Minecraft
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.SvoShopScreen
import java.util.function.Supplier

/**
 * Пакет для передачи баланса игрока от сервера к клиенту.
 * Используется вместо DataSlot, так как DataSlot ограничен 16 битами (short).
 */
class PlayerBalancePacket(val balance: Int) {

    companion object {
        /**
         * Кодирует пакет в буфер для передачи по сети
         */
        fun encode(packet: PlayerBalancePacket, buffer: FriendlyByteBuf) {
            buffer.writeInt(packet.balance)
        }

        /**
         * Декодирует пакет из буфера
         */
        fun decode(buffer: FriendlyByteBuf): PlayerBalancePacket {
            return PlayerBalancePacket(buffer.readInt())
        }

        /**
         * Обрабатывает полученный пакет на клиенте
         */
        fun handle(packet: PlayerBalancePacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                // Выполняется в главном потоке клиента
                val minecraft = Minecraft.getInstance()
                val screen = minecraft.screen

                if (screen is SvoShopScreen) {
                    screen.updateBalance(packet.balance)
                }
            }
            ctx.get().packetHandled = true
        }
    }
}
