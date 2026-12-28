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

/** Saved options of the Sparkle Aura, part of the Wardrobe settings. Percent values are 100 = as designed. */
public final class AuraSettings implements PaletteSettings {
    public static final int MAX_HEIGHT = 16;

    public boolean enabled = false;
    public AuraShape shape = AuraShape.STARS;
    public WingPalette palette = WingPalette.SPARKLE;
    /** The colours of {@link WingPalette#CUSTOM} as 0xRRGGBB. */
    public List<Integer> customColors = new ArrayList<>(List.of(0x19D3FF, 0xB14CFF));
    public int staticColor = 0x19D3FF;
    /** 0 = every particle keeps its colour. */
    public int chromaSpeedPercent = 0;
    public boolean reversed = false;
    /** The particles circle the other way round. */
    public boolean circleReversed = false;
    /** Moves the aura up or down, in model pixels. */
    public int height = 0;
    public int amountPercent = 100;
    public int sizePercent = 100;
    /** 100 reaches to the edge of the 3x3 blocks around you. */
    public int radiusPercent = 100;
    public int speedPercent = 100;

    /** An unknown name in the config file loads as null. */
    public AuraShape shape() {
        return shape == null ? AuraShape.STARS : shape;
    }

    @Override
    public WingPalette palette() {
        return palette == null ? WingPalette.SPARKLE : palette;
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

    int height() {
        return Math.clamp(height, -MAX_HEIGHT, MAX_HEIGHT);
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
