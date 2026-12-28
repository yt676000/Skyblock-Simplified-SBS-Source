/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sbs.modid.client.helper.visual.render.GradientPanes;

/**
 * Restyle Menu Panes: the chest half of the menu texture is drawn without the slots of restyled panes.
 *
 * <p>Left out rather than painted over, because a resource pack's menu may be see-through. The parts
 * are drawn with the arguments of the call itself, so a texture another mod put in is kept.
 */
@Mixin(ContainerScreen.class)
public abstract class ChestPaneSlotsMixin {

    @WrapOperation(method = "extractBackground", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"))
    private void skyblockSimplified$chestWithoutPaneSlots(GuiGraphicsExtractor g, RenderPipeline pipeline,
            Identifier texture, int x, int y, float u, float v, int width, int height,
            int textureWidth, int textureHeight, Operation<Void> original) {
        GradientPanes.chestTexture((ContainerScreen) (Object) this, width, height,
                (partX, partY, partU, partV, partWidth, partHeight) -> original.call(g, pipeline, texture,
                        x + partX, y + partY, u + partU, v + partV, partWidth, partHeight,
                        textureWidth, textureHeight));
    }
}
