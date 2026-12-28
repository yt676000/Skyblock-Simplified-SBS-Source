/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.ArrayList;
import java.util.List;

/** Saved options of one {@link WornKind.Slot}, part of the Wardrobe settings. Percent values are 100 = as designed. */
public final class WornSettings implements PaletteSettings {
    public static final int MAX_HEIGHT = 8;
    public static final int MAX_DISTANCE = 8;

    public boolean enabled = false;
    /** {@code null}: the first one its slot offers. */
    public WornKind kind;
    public int sizePercent = 100;
    /** Moves it up or down, in model pixels. */
    public int height = 0;
    /** Gap to the back, in model pixels. */
    public int distance = 0;
    public int speedPercent = 100;
    public int strengthPercent = 100;
    public int glowPercent = 100;

    /** It keeps the colours it was designed in; off = {@link #palette}. */
    public boolean originalColors = true;
    public WingPalette palette = WingPalette.RGB;
    /** The colours of {@link WingPalette#CUSTOM} as 0xRRGGBB. */
    public List<Integer> customColors = new ArrayList<>(List.of(0x19D3FF, 0xB14CFF));
    public int staticColor = 0x19D3FF;
    public int chromaSpeedPercent = 100;
    public boolean reversed = false;

    /** Also right for a config file that names something from another slot, or nothing known. */
    public WornKind kind(WornKind.Slot slot) {
        return kind == null || kind.slot != slot ? WornKind.of(slot)[0] : kind;
    }

    public int height() {
        return Math.clamp(height, -MAX_HEIGHT, MAX_HEIGHT);
    }

    public int distance() {
        return Math.clamp(distance, 0, MAX_DISTANCE);
    }

    @Override
    public WingPalette palette() {
        return palette == null ? WingPalette.RGB : palette;
    }

    @Override
    public void setPalette(WingPalette palette) {
        this.palette = palette;
    }

    @Override
    public List<Integer> ownColors() {
        return customColors;
    }

    @Override
    public void setOwnColors(List<Integer> colors) {
        customColors = colors;
    }

    @Override
    public int staticColor() {
        return staticColor;
    }

    @Override
    public void setStaticColor(int rgb) {
        staticColor = rgb;
    }

    @Override
    public int chromaSpeedPercent() {
        return chromaSpeedPercent;
    }

    @Override
    public void setChromaSpeedPercent(int percent) {
        chromaSpeedPercent = percent;
    }

    @Override
    public boolean reversed() {
        return reversed;
    }

    @Override
    public void setReversed(boolean reversed) {
        this.reversed = reversed;
    }
}
