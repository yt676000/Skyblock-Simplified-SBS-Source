/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.core.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.etherwarp.TeleportGlide;

/**
 * Smooth Teleport's camera: once the camera sits at the player's eyes, {@link TeleportGlide} may hold
 * it back for a moment. First person only - a detached camera (third person, freecam) is left alone.
 */
@Mixin(Camera.class)
public abstract class TeleportGlideCameraMixin {

    @Shadow
    private boolean detached;

    @Shadow
    private Vec3 position;

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void skyblockSimplified$teleportGlide(float partialTick, CallbackInfo ci) {
        if (this.detached) {
            return;
        }
        Vec3 glide = TeleportGlide.cameraPosition(this.position);
        if (glide != null) {
            setPosition(glide);
        }
    }
}
