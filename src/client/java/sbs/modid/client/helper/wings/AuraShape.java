/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

/** What the aura is made of, as cells of {@code textures/wings/particles.png}. Never rename one: saved. */
public enum AuraShape {
    STARS("Stars", 0, 1, 2),
    SNOWFLAKES("Snow", 3, 4, 5),
    HEARTS("Hearts", 6, 7),
    FLAMES("Flames", 12, 13);

    private final String label;
    private final int[] cells;

    AuraShape(String label, int... cells) {
        this.label = label;
        this.cells = cells;
    }

    public String label() {
        return label;
    }

    int cells() {
        return cells.length;
    }

    int cell(int index) {
        return cells[index];
    }
}
