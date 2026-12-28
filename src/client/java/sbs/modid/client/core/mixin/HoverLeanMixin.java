/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.wings.HoverLean;

/** Leans the whole model in hover mode, with everything worn on it. Zero for every other player. */
@Mixin(AvatarRenderer.class)
public abstract class HoverLeanMixin {

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
            at = @At("RETURN"))
    private void skyblockSimplified$lean(AvatarRenderState state, PoseStack pose, float bodyRot, float scale, CallbackInfo ci) {
        HoverLean.Wearer wearer = (HoverLean.Wearer) state;
        HoverLean.apply(pose, wearer.sbs$leanForward(), wearer.sbs$leanRight());
    }
}
