/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.List;

/** Colours that run through the wings and the aura. Each palette is a closed loop, so the flow has no seam. */
public enum WingPalette {
    RGB("RGB", 0xFF0000, 0xFFFF00, 0x00FF00, 0x00FFFF, 0x0000FF, 0xFF00FF),
    AURORA("Aurora", 0x1CFFA0, 0x18D6D0, 0x3A7BFF, 0x9B4DFF, 0x2FE6B8),
    SUNSET("Sunset", 0xFFB02E, 0xFF5A3C, 0xFF2E7E, 0x8E3BFF),
    OCEAN("Ocean", 0x0B4DFF, 0x12A5FF, 0x2FF3E0, 0x1470FF),
    FIRE("Fire", 0xFF2A00, 0xFF7A00, 0xFFD21F, 0xFF5200),
    SPARKLE("Sparkle", 0x38F0FF, 0xF2FBFF, 0xF08CFF),
    GOLD("Gold", 0xFFC23C, 0xFFF3C8, 0xFF8038),
    ICE("Ice", 0x9CDCFF, 0xF4FCFF, 0x5AB4FF),
    LOVE("Love", 0xFF4F86, 0xFFA0CC, 0xFFF0F6),
    /** The player's own colours, mixed into each other in their order. */
    CUSTOM("Custom"),
    /** One colour for everything, nothing runs. */
    STATIC("Static");

    public static final int MAX_CUSTOM_COLORS = 6;

    private final String label;
    private final int[] colors;

    WingPalette(String label, int... colors) {
        this.label = label;
        this.colors = colors;
    }

    public String label() {
        return label;
    }

    /**
     * Writes this palette's colours into {@code out}, which holds at least {@link #MAX_CUSTOM_COLORS},
     * and returns how many there are (never 0). Copies instead of handing out a list, so a frame
     * allocates nothing.
     */
    public int fill(PaletteSettings settings, int[] out) {
        if (this == STATIC) {
            out[0] = settings.staticColor();
            return 1;
        }
        int count = 0;
        List<Integer> own = settings.ownColors();
        if (this == CUSTOM && own != null) {
            for (int i = 0; i < own.size() && count < MAX_CUSTOM_COLORS; i++) {
                Integer color = own.get(i);   // null after a hand-edited config
                if (color != null) {
                    out[count++] = color;
                }
            }
        }
        if (count > 0) {
            return count;
        }
        int[] source = this == CUSTOM ? RGB.colors : colors;
        System.arraycopy(source, 0, out, 0, source.length);
        return source.length;
    }

    /**
     * Colour at {@code position} (any number, one loop per 1.0) as opaque ARGB.
     *
     * @param colors     0xRRGGBB values, of which the first {@code count} are used
     * @param saturation 1 = palette colour, 0 = white
     * @param brightness 0..1
     */
    public static int sample(int[] colors, int count, float position, float saturation, float brightness) {
        float place = (position - (float) Math.floor(position)) * count;
        int index = Math.min((int) place, count - 1);
        int from = colors[index];
        int to = colors[(index + 1) % count];
        float mix = place - index;
        int argb = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            float channel = (from >> shift & 0xFF) * (1 - mix) + (to >> shift & 0xFF) * mix;
            channel = (255 + (channel - 255) * saturation) * brightness;
            argb = argb << 8 | Math.clamp(Math.round(channel), 0, 255);
        }
        return argb;
    }
}
