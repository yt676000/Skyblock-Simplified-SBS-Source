/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.model;

/** How a rare Diana creature's own body is drawn: as it is, outlined, filled with a colour, or both. */
public enum CreatureBodyStyle {
    OFF("Off", false, false),
    /** Vanilla's glowing silhouette in the creature's colour - only while it is in plain sight. */
    OUTLINE("Outline", true, false),
    /** The whole model, armour included, painted in the creature's colour. */
    FILL("Fill", false, true),
    BOTH("Outline + Fill", true, true);

    private final String displayName;
    private final boolean outline;
    private final boolean fill;

    CreatureBodyStyle(String displayName, boolean outline, boolean fill) {
        this.displayName = displayName;
        this.outline = outline;
        this.fill = fill;
    }

    public String displayName() {
        return displayName;
    }

    public boolean outline() {
        return outline;
    }

    public boolean fill() {
        return fill;
    }
}
