package ru.lavafrai.svogame.score.network.packets

import net.minecraft.client.Minecraft
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.gui.ShopTransactionResultSerializer
import ru.lavafrai.svogame.score.gui.SvoShopScreen
import java.util.function.Supplier

/**
 * Пакет для передачи результата транзакции от сервера к клиенту.
 * Содержит сериализованное строковое представление ShopTransactionResult.
 */
class ShopTransactionResultPacket(val serializedResult: String) {

    companion object {
        /**
         * Кодирует пакет в буфер для передачи по сети
         */
        fun encode(packet: ShopTransactionResultPacket, buffer: FriendlyByteBuf) {
            buffer.writeUtf(packet.serializedResult)
        }

        /**
         * Декодирует пакет из буфера
         */
        fun decode(buffer: FriendlyByteBuf): ShopTransactionResultPacket {
            return ShopTransactionResultPacket(buffer.readUtf())
        }

        /**
         * Обрабатывает полученный пакет на клиенте
         */
        fun handle(packet: ShopTransactionResultPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                // Выполняется в главном потоке клиента
                val minecraft = Minecraft.getInstance()
                val screen = minecraft.screen

                if (screen is SvoShopScreen) {
                    val result = ShopTransactionResultSerializer.deserialize(packet.serializedResult)
                    if (result != null) {
                        screen.handleTransactionResult(result)
                    }
                }
            }
            ctx.get().packetHandled = true
        }
    }
}
