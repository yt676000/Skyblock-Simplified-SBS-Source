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

/** Saved options of the light trail, part of the Wardrobe settings. Percent values are 100 = as designed. */
public final class TrailSettings implements PaletteSettings {
    public static final int MIN_SECONDS = 1;
    public static final int MAX_SECONDS = 10;
    public static final int MAX_HEIGHT = 16;

    public boolean enabled = false;
    public TrailKind kind = TrailKind.BAND;
    /** How long the light stays where you were, fading included. */
    public int seconds = 3;
    public int widthPercent = 100;
    /** How far apart the strands are, for the shapes that have more than one. */
    public int spreadPercent = 100;
    /** Moves the trail up or down, in model pixels. */
    public int height = 0;
    public int brightnessPercent = 100;
    /** Whether you also see it in first person, when you look back. */
    public boolean firstPerson = true;

    public WingPalette palette = WingPalette.RGB;
    /** The colours of {@link WingPalette#CUSTOM} as 0xRRGGBB. */
    public List<Integer> customColors = new ArrayList<>(List.of(0x19D3FF, 0xB14CFF));
    public int staticColor = 0x19D3FF;
    public int chromaSpeedPercent = 100;
    public boolean reversed = false;

    /** An unknown name in the config file loads as null. */
    public TrailKind kind() {
        return kind == null ? TrailKind.BAND : kind;
    }

    public int seconds() {
        return Math.clamp(seconds, MIN_SECONDS, MAX_SECONDS);
    }

    public int height() {
        return Math.clamp(height, -MAX_HEIGHT, MAX_HEIGHT);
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
