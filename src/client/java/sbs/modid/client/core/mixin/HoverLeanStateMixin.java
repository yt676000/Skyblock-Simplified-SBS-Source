/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import sbs.modid.client.helper.wings.HoverLean;

/** Keeps the lean of hover mode with the picture of the player it was worked out for. */
@Mixin(AvatarRenderState.class)
public abstract class HoverLeanStateMixin implements HoverLean.Wearer {

    @Unique
    private float sbs$leanForward;

    @Unique
    private float sbs$leanRight;

    @Override
    public void sbs$setLean(float forward, float right) {
        sbs$leanForward = forward;
        sbs$leanRight = right;
    }

    @Override
    public float sbs$leanForward() {
        return sbs$leanForward;
    }

    @Override
    public float sbs$leanRight() {
        return sbs$leanRight;
    }
}
