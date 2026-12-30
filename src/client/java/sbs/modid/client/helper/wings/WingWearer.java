/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/** Attached to every player render state: what that state wears from the wardrobe, {@code null} for nothing. */
public interface WingWearer {

    WingRig sbs$wings();

    void sbs$setWings(WingRig wings);

    /** 0..1, how much of the wings is to be seen. */
    float sbs$wingOpacity();

    void sbs$setWingOpacity(float opacity);

    /** Whether the cape is left out, because something else is worn on the back. */
    boolean sbs$capeHidden();

    void sbs$setCapeHidden(boolean hidden);

    ArmorRig sbs$armor();

    void sbs$setArmor(ArmorRig armor);
}
