/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import java.util.List;

/** Colour options that the wings and the aura share, so both offer the same choices. */
public interface PaletteSettings {

    /** Never {@code null}, whatever the config file says. */
    WingPalette palette();

    void setPalette(WingPalette palette);

    /** The colours of {@link WingPalette#CUSTOM} as 0xRRGGBB; may be edited in place. May be {@code null}. */
    List<Integer> ownColors();

    void setOwnColors(List<Integer> colors);

    /** The single colour of {@link WingPalette#STATIC}. */
    int staticColor();

    void setStaticColor(int rgb);

    int chromaSpeedPercent();

    void setChromaSpeedPercent(int percent);

    /** The colours run the other way. */
    boolean reversed();

    void setReversed(boolean reversed);
}
