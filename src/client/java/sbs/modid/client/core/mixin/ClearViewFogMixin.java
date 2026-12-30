/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.LavaFogEnvironment;
import net.minecraft.client.renderer.fog.environment.PowderedSnowFogEnvironment;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;

/**
 * Clear View: pushes the fog of water, lava and powder snow past everything drawable, each behind its
 * own switch.
 *
 * <p>Only the one environment vanilla picked for the frame runs. Blindness and darkness are
 * environments of their own and are not touched, so an effect a fight puts on the player stays.
 */
@Mixin({WaterFogEnvironment.class, LavaFogEnvironment.class, PowderedSnowFogEnvironment.class})
public abstract class ClearViewFogMixin {

    @Inject(method = "setupFog", at = @At("TAIL"))
    private void skyblockSimplified$clearView(FogData fog, Camera camera, ClientLevel level, float renderDistance,
                                              DeltaTracker deltaTracker, CallbackInfo ci) {
        SBSConfig.VisualsSettings cfg = ConfigManager.getInstance().get().visuals;
        Object self = this;
        boolean clear = self instanceof WaterFogEnvironment ? cfg.clearViewWater
                : self instanceof LavaFogEnvironment ? cfg.clearViewLava : cfg.clearViewPowderSnow;
        if (!clear) {
            return;
        }
        // Finite and in order, like FarTerrainFogMixin: an infinity would reach the fog shader.
        float far = Math.max(4096.0f, renderDistance * 4.0f);
        fog.environmentalStart = far;
        fog.environmentalEnd = far * 1.25f;
        fog.skyEnd = far;
        fog.cloudEnd = far * 1.25f;
    }
}
