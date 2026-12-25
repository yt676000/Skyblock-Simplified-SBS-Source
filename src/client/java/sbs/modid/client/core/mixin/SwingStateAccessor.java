/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Write access to an entity's arm swing, for the Loadouts preview model's mirror. Since 26.3 the
 * swing lives in its own object that only the entity's tick advances, and the preview never ticks.
 */
@Mixin(LivingEntity.SwingState.class)
public interface SwingStateAccessor {

    @Accessor("currentSwing")
    void sbs$setCurrentSwing(LivingEntity.SwingDescription swing);

    @Accessor("animation")
    void sbs$setAnimation(float animation);

    @Accessor("oldAnimation")
    void sbs$setOldAnimation(float animation);
}
