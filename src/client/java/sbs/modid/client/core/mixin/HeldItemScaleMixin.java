/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import sbs.modid.client.core.config.ConfigManager;

/**
 * The Animation &amp; Scaling module's <b>item size</b>: scales the first-person held item by the
 * configured percentage. The scale is applied to the pose right before the in-hand item renders,
 * so it grows/shrinks around its hand anchor – 100% is vanilla, 1000% is ten times larger and 0%
 * hides the item completely (the render is skipped).
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HeldItemScaleMixin {

    /** Both submits of {@code submitArmWithItem}: the crossbow has its own branch in vanilla. */
    @Redirect(method = "submitArmWithItem",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void skyblockSimplified$scaleHeldItem(ItemStackRenderState item, PoseStack poseStack,
                                                  SubmitNodeCollector collector, int light, int overlay,
                                                  int outline, PlayerRenderState player,
                                                  FirstPersonHandsAndItemsRenderState hands, float partialTick,
                                                  float pitch, InteractionHand hand, float attack,
                                                  ItemStack stack, float height, PoseStack armPose,
                                                  SubmitNodeCollector armCollector, int armLight) {
        var settings = ConfigManager.getInstance().get().animationScaling;
        if (!settings.itemViewMode.firstPerson()) {
            item.submit(poseStack, collector, light, overlay, outline);
            return; // transform is configured for third person only
        }
        int percent = settings.itemSize;
        if (percent <= 0) {
            return; // 0% – the held item is invisible

        }
        boolean mainHand = hand == InteractionHand.MAIN_HAND;
        int offsetX = settings.handOffsetX(mainHand);
        int offsetY = settings.handOffsetY(mainHand);
        int offsetZ = settings.handOffsetZ(mainHand);
        if (offsetX != 0 || offsetY != 0 || offsetZ != 0) {
            poseStack.translate(offsetX / 100.0F, offsetY / 100.0F, offsetZ / 100.0F);
        }
        if (percent != 100) {
            float scale = Math.min(percent, 1000) / 100.0F;
            poseStack.scale(scale, scale, scale);
        }
        item.submit(poseStack, collector, light, overlay, outline);
    }
}
