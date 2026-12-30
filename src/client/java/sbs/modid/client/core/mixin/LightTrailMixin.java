/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.wings.Footprints;
import sbs.modid.client.helper.wings.LightTrails;

/**
 * The Wardrobe's light trail and footprints: hands them in together with the entities, so the game draws them with everything else that is
 * see-through and hides them behind terrain.
 */
@Mixin(LevelRenderer.class)
public abstract class LightTrailMixin {

    @Inject(method = "submitEntities", at = @At("TAIL"))
    private void skyblockSimplified$submitLightTrail(PoseStack pose, LevelRenderState state, SubmitNodeCollector collector,
                                                     CallbackInfo ci) {
        Footprints.submitWorld(pose, state.cameraRenderState, collector);
        LightTrails.submitWorld(pose, state.cameraRenderState, collector);
    }
}
