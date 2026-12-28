/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import net.minecraft.resources.Identifier;
import sbs.modid.SkyblockSimplifiedSBS;

/** The armours of the wardrobe. The names are saved in the config: never rename one. */
public enum ArmorKind {
    AURORA("Aurora", "aurora"),
    DRAGON("Dragon", "dragon");

    private final String label;
    final String file;
    final Identifier texture;
    final Identifier tint;

    ArmorKind(String label, String file) {
        this.label = label;
        this.file = file;
        texture = SkyblockSimplifiedSBS.id("textures/armor/" + file + ".png");
        tint = SkyblockSimplifiedSBS.id("textures/armor/" + file + "_tint.png");
    }

    public String label() {
        return label;
    }
}
