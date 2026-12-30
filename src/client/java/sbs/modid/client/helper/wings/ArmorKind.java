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
    AURORA("Aurora", "aurora", false),
    DRAGON("Dragon", "dragon", true),
    /** Dark metal with gears, made to go with {@link WingStyle#MECHA}. */
    MECHA("Mecha", "mecha", true),
    /** Light steel shaped like blades. */
    MECHA_BLADES("Mecha Blades", "mecha_blades", true);

    private final String label;
    final String file;
    final Identifier texture;
    final Identifier tint;
    /** Whether it has a helmet and its pieces are switched one by one; otherwise it is worn as a whole. */
    final boolean inPieces;

    ArmorKind(String label, String file, boolean inPieces) {
        this.label = label;
        this.file = file;
        this.inPieces = inPieces;
        texture = SkyblockSimplifiedSBS.id("textures/armor/" + file + ".png");
        tint = SkyblockSimplifiedSBS.id("textures/armor/" + file + "_tint.png");
    }

    public boolean inPieces() {
        return inPieces;
    }

    public String label() {
        return label;
    }
}
