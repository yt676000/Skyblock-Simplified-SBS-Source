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

/** Saved options of the footprints, part of the Wardrobe settings. Percent values are 100 = as designed. */
public final class FootprintSettings implements PaletteSettings {
    public static final int MIN_DURATION = 50;
    public static final int MAX_DURATION = 200;

    public boolean enabled = false;
    public FootprintKind kind = FootprintKind.FLAMES;
    /** How long a print lasts, fading included. */
    public int durationPercent = 100;
    public int opacityPercent = 100;
    /** Whether you also see them in first person. */
    public boolean firstPerson = true;
    /** None in the Catacombs and in Kuudra's Hollow, where the ground shows what to step out of. */
    public boolean hideInDungeons = true;

    public boolean originalColors = true;
    public WingPalette palette = WingPalette.RGB;
    /** The colours of {@link WingPalette#CUSTOM} as 0xRRGGBB. */
    public List<Integer> customColors = new ArrayList<>(List.of(0x19D3FF, 0xB14CFF));
    public int staticColor = 0x19D3FF;
    public int chromaSpeedPercent = 100;
    public boolean reversed = false;

    /** An unknown name in the config file loads as null. */
    public FootprintKind kind() {
        return kind == null ? FootprintKind.FLAMES : kind;
    }

    float seconds() {
        return kind().seconds * Math.clamp(durationPercent, MIN_DURATION, MAX_DURATION) / 100f;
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
