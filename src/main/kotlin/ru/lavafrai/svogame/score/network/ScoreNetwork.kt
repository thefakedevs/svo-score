@file:Suppress("INFERRED_INVISIBLE_RETURN_TYPE_WARNING")

package ru.lavafrai.svogame.score.network

import net.minecraft.resources.ResourceLocation
import net.minecraftforge.network.NetworkRegistry
import net.minecraftforge.network.simple.SimpleChannel
import ru.lavafrai.svogame.score.SvoScoreMod
import ru.lavafrai.svogame.score.network.packets.ShopActionPacket
import ru.lavafrai.svogame.score.network.packets.ShopContentPacket
import ru.lavafrai.svogame.score.network.packets.ShopTransactionResultPacket
import ru.lavafrai.svogame.score.network.packets.PlayerBalancePacket
import ru.lavafrai.svogame.score.network.packets.ShopStatePacket

object ScoreNetwork {
    private const val PROTOCOL_VERSION = "1"
    val CHANNEL: SimpleChannel = NetworkRegistry.newSimpleChannel(
        ResourceLocation(SvoScoreMod.MODID, "main"),
        { PROTOCOL_VERSION },
        { it == PROTOCOL_VERSION },
        { it == PROTOCOL_VERSION }
    )

    private var packetId = 0
    private fun nextId() = packetId++

    fun register() {
        CHANNEL.registerMessage(
            nextId(),
            ShopActionPacket::class.java,
            ShopActionPacket::encode,
            ShopActionPacket::decode,
            ShopActionPacket::handle
        )
        CHANNEL.registerMessage(
            nextId(),
            ShopContentPacket::class.java,
            ShopContentPacket::encode,
            ShopContentPacket::decode,
            ShopContentPacket::handle
        )
        CHANNEL.registerMessage(
            nextId(),
            ShopTransactionResultPacket::class.java,
            ShopTransactionResultPacket::encode,
            ShopTransactionResultPacket::decode,
            ShopTransactionResultPacket::handle
        )
        CHANNEL.registerMessage(
            nextId(),
            PlayerBalancePacket::class.java,
            PlayerBalancePacket::encode,
            PlayerBalancePacket::decode,
            PlayerBalancePacket::handle
        )
        CHANNEL.registerMessage(
            nextId(),
            ShopStatePacket::class.java,
            ShopStatePacket::encode,
            ShopStatePacket::decode,
            ShopStatePacket::handle
        )
    }
}
