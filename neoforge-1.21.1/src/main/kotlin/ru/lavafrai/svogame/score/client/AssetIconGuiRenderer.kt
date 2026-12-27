package ru.lavafrai.svogame.score.client

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import ru.lavafrai.svogame.score.items.NetworkAssetIconItem

object AssetIconGuiRenderer {
    fun render(guiGraphics: GuiGraphics, stack: ItemStack, x: Int, y: Int, size: Int = 16): Boolean {
        if (NetworkAssetIconItem.iconTag(stack) == null) {
            return false
        }

        when (val state = ClientAssetIconCache.getOrSchedule(stack)) {
            AssetIconState.Loading -> blit(guiGraphics, ClientAssetIconCache.loadingTexture, x, y, size, 16, 16)
            is AssetIconState.Ready -> blit(guiGraphics, state.texture, x, y, size, state.width, state.height)
            AssetIconState.Failed -> blit(guiGraphics, ClientAssetIconCache.missingTexture, x, y, size, 16, 16)
        }
        return true
    }

    private fun blit(
        guiGraphics: GuiGraphics,
        texture: ResourceLocation,
        x: Int,
        y: Int,
        size: Int,
        textureWidth: Int,
        textureHeight: Int,
    ) {
        RenderSystem.enableBlend()
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f)
        guiGraphics.blit(
            texture,
            x,
            y,
            size,
            size,
            0.0f,
            0.0f,
            textureWidth,
            textureHeight,
            textureWidth,
            textureHeight,
        )
        RenderSystem.disableBlend()
    }
}
