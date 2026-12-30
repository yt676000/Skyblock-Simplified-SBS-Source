/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sbs.modid.client.combat.diana.render.CreatureFillCollector;
import sbs.modid.client.combat.diana.render.CreatureFillState;

/**
 * Rare Diana creatures, "Fill": the whole submit of a tagged creature runs with a collector that
 * paints every model piece in its colour ({@link CreatureFillCollector}). The colour was put on the
 * state at extraction ({@code RareCreatureOutlineMixin}). Untagged entities cost one int read.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class RareCreatureFillMixin {

    @ModifyVariable(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"), argsOnly = true)
    private SubmitNodeCollector skyblockSimplified$fillCollector(SubmitNodeCollector collector,
                                                                 @Local(argsOnly = true) LivingEntityRenderState state) {
        int fill = ((CreatureFillState) state).sbs$creatureFill();
        return fill == 0 ? collector : CreatureFillCollector.wrap(collector, fill);
    }
}
