/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.framewarp.FrameWarp;

/**
 * Frame Warp hook (developer prototype): right after the world is drawn into the main target and
 * before the held item, so the warp moves the world only - hand, crosshair and HUD are drawn on
 * top afterwards and stay still. See {@link FrameWarp}.
 */
@Mixin(GameRenderer.class)
public abstract class FrameWarpMixin {

    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "renderLevel",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand"))
    private void skyblockSimplified$frameWarp(DeltaTracker deltaTracker, CallbackInfo ci) {
        GameRenderer self = (GameRenderer) (Object) this;
        FrameWarp.apply(this.minecraft, self.mainRenderTarget(),
                self.gameRenderState().levelRenderState.cameraRenderState);
    }
}
