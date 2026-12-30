/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/** What the footprints are made of. The names are saved in the config: never rename one. */
public enum FootprintKind {
    FLAMES("Flames", "Scorched prints with low flames. They go with the Blaze, Dragon and Demon wings.", 1.6f,
            0xE02A00, 0xFF7A12, 0xFFE08A),
    ICE("Ice", "Frost that spreads around the print, with small crystals. It goes with the Frost and Glass wings.", 2.2f,
            0x4FA6F2, 0x9CDCFF, 0xF4FCFF),
    BLOSSOMS("Blossoms", "Prints of petals with blossoms that open and come apart. Autumn colours make them leaves.", 2.4f,
            0xE2558A, 0xFF9CC2, 0xFFF0F6);

    private final String label;
    private final String description;
    /** How long a print lasts as designed. */
    final float seconds;
    /** The colours it was designed in: deep, middle and bright. */
    final int deep;
    final int middle;
    final int bright;

    FootprintKind(String label, String description, float seconds, int deep, int middle, int bright) {
        this.label = label;
        this.description = description;
        this.seconds = seconds;
        this.deep = deep;
        this.middle = middle;
        this.bright = bright;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }
}
