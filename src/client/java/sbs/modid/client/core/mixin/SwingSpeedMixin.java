/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.core.config.ConfigManager;

/**
 * The Animation &amp; Scaling module's <b>swing speed</b>: scales the local player's swing (attack)
 * animation duration by the configured percentage. Since 26.3 a swing
 * takes its length from {@code getModifiedSwingDuration} once, when it starts, and keeps it, so
 * stretching or shrinking that value changes how fast the arm swings – 100% is vanilla, 10% swings
 * ten times slower, 999999% is near-instant. 0% freezes the arm, and does that on the way out in
 * {@code getSwingAnimation}: an endless length would stay on the running swing after the setting
 * went back up, and vanilla starts no new swing before the old one is half done.
 *
 * <p>Client-side visual only: the punch packet goes out for every click, whatever the arm does.
 */
@Mixin(LivingEntity.class)
public abstract class SwingSpeedMixin {

    @Inject(method = "getModifiedSwingDuration", at = @At("RETURN"), cancellable = true)
    private void skyblockSimplified$scaleSwingDuration(CallbackInfoReturnable<Integer> cir) {
        int percent = ConfigManager.getInstance().get().animationScaling.swingSpeed;
        if (percent == 100 || percent <= 0 || (Object) this != Minecraft.getInstance().player) {
            return;
        }
        int base = cir.getReturnValueI();
        cir.setReturnValue(Math.max(1, (int) Math.round(base * 100.0 / percent)));
    }

    @Inject(method = "getSwingAnimation", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$freezeSwing(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (ConfigManager.getInstance().get().animationScaling.swingSpeed <= 0
                && (Object) this == Minecraft.getInstance().player) {
            cir.setReturnValue(0.0F);
        }
    }
}
