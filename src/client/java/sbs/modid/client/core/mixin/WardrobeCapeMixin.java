/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.wings.WingWearer;

/**
 * Leaves out the cape of a player who wears something of the Wardrobe in its place. Not through
 * {@code showCape}: {@link SbsCapeMixin} and the wardrobe's preview both set that one themselves.
 */
@Mixin(CapeLayer.class)
public abstract class WardrobeCapeMixin {

    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
            at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$hideCape(PoseStack pose, SubmitNodeCollector collector, int light,
                                             AvatarRenderState state, float yRot, float xRot, CallbackInfo ci) {
        if (((WingWearer) state).sbs$capeHidden()) {
            ci.cancel();
        }
    }
}
