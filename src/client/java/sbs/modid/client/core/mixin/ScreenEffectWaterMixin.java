/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.core.config.ConfigManager;

/**
 * Clear View Under Water: leaves out the water texture over the screen. The fog is {@link ClearViewFogMixin}.
 *
 * <p>The handler takes none of the arguments: the first one differs between Minecraft 26.2 and 26.3.
 */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectWaterMixin {

    @Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
    private static void skyblockSimplified$clearWater(CallbackInfo ci) {
        if (ConfigManager.getInstance().get().visuals.clearViewWater) {
            ci.cancel();
        }
    }
}
