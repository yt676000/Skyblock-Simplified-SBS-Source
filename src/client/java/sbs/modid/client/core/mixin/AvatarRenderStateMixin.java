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
import sbs.modid.client.helper.wings.ArmorRig;
import sbs.modid.client.helper.wings.WingRig;
import sbs.modid.client.helper.wings.WingWearer;

/** Lets a player's render state carry the wings and the armour it was extracted with. */
@Mixin(AvatarRenderState.class)
public abstract class AvatarRenderStateMixin implements WingWearer {

    @Unique
    private WingRig sbs$wings;

    @Unique
    private float sbs$wingOpacity = 1;

    @Unique
    private boolean sbs$capeHidden;

    @Unique
    private ArmorRig sbs$armor;

    @Override
    public WingRig sbs$wings() {
        return sbs$wings;
    }

    @Override
    public void sbs$setWings(WingRig wings) {
        this.sbs$wings = wings;
    }

    @Override
    public float sbs$wingOpacity() {
        return sbs$wingOpacity;
    }

    @Override
    public void sbs$setWingOpacity(float opacity) {
        this.sbs$wingOpacity = opacity;
    }

    @Override
    public boolean sbs$capeHidden() {
        return sbs$capeHidden;
    }

    @Override
    public void sbs$setCapeHidden(boolean hidden) {
        this.sbs$capeHidden = hidden;
    }

    @Override
    public ArmorRig sbs$armor() {
        return sbs$armor;
    }

    @Override
    public void sbs$setArmor(ArmorRig armor) {
        this.sbs$armor = armor;
    }
}
