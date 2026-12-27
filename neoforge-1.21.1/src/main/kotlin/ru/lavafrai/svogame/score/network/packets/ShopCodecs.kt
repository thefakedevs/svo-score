package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.world.item.ItemStack

internal fun RegistryFriendlyByteBuf.writeItem(stack: ItemStack) = ItemStack.OPTIONAL_STREAM_CODEC.encode(this, stack)
internal fun RegistryFriendlyByteBuf.readItem(): ItemStack = ItemStack.OPTIONAL_STREAM_CODEC.decode(this)
internal fun RegistryFriendlyByteBuf.writeComponent(text: Component) = ComponentSerialization.STREAM_CODEC.encode(this, text)
internal fun RegistryFriendlyByteBuf.readComponent(): Component = ComponentSerialization.STREAM_CODEC.decode(this)
