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
import net.minecraft.world.entity.EquipmentSlot;

/** Saved options of the armour, part of the Wardrobe settings. Percent values are 100 = as designed. */
public final class ArmorSettings implements PaletteSettings {

    public boolean enabled = false;
    public ArmorKind kind = ArmorKind.AURORA;
    // Which pieces are on, for every kind but the Aurora Armour, which is worn as a whole.
    public boolean helmet = true;
    public boolean chestplate = true;
    public boolean leggings = true;
    public boolean boots = true;
    /** Only the Dragon Armour has one. */
    public boolean tail = true;
    /** The colours it was painted in instead of the palette. */
    public boolean originalColors = true;
    /** The Aurora Armour has no helmet of its own, so without this the worn one stays visible. */
    public boolean hideHelmet = true;
    public WingPalette palette = WingPalette.AURORA;
    /** The colours of {@link WingPalette#CUSTOM} as 0xRRGGBB. */
    public List<Integer> customColors = new ArrayList<>(List.of(0x19D3FF, 0xB14CFF));
    public int staticColor = 0x19D3FF;
    public int chromaSpeedPercent = 100;
    public boolean reversed = false;
    public int glowPercent = 100;

    /** An unknown name in the config file loads as null. */
    public ArmorKind kind() {
        return kind == null ? ArmorKind.AURORA : kind;
    }

    /** Whether it takes the place of what is worn there. */
    boolean covers(EquipmentSlot slot) {
        boolean pieces = kind().inPieces;
        return switch (slot) {
            case HEAD -> pieces ? helmet : hideHelmet;
            case CHEST -> !pieces || chestplate;
            case LEGS -> !pieces || leggings;
            case FEET -> !pieces || boots;
            default -> false;
        };
    }

    boolean hasTail() {
        return enabled && tail && kind() == ArmorKind.DRAGON;
    }

    @Override
    public WingPalette palette() {
        return palette == null ? WingPalette.AURORA : palette;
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
