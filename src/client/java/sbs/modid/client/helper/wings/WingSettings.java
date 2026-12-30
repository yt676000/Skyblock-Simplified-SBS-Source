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

/**
 * Saved options of the wings, part of the Wardrobe settings. Percent values are 100 = as
 * designed; the ranges the player can pick from are the sliders' in the wardrobe screen.
 */
public final class WingSettings implements PaletteSettings {
    public static final int MIN_BACK_ANGLE = 10;
    public static final int MAX_BACK_ANGLE = 45;
    public static final int MAX_SPRINT_FOLD = 40;
    public static final int MAX_HEIGHT = 8;
    public static final int MAX_DISTANCE = 8;
    public static final int MIN_FALL_SPEED = 10;
    public static final int MAX_FALL_SPEED = 200;
    public static final int MIN_STOP_SPEED = 50;
    public static final int MAX_STOP_SPEED = 300;

    public boolean enabled = false;
    public WingStyle style = WingStyle.CYBER;

    public int sizePercent = 100;
    /** How much of the wings is to be seen, so that large ones do not hide what is in front of you; 0 = nothing. */
    public int opacityPercent = 100;
    /** How far the wings point backwards instead of straight to the side, in degrees. */
    public int backAngle = 25;
    /** How far the wings fold back further while sprinting, in degrees. */
    public int sprintFold = 15;
    /** The engine of the Mecha wings points straight back while its wearer sprints on the ground. Off = at most 45 degrees. */
    public boolean engineBackInSprint = false;
    /** Moves the wings up or down the back, in model pixels. */
    public int height = 0;
    /** Gap between the back and the wings, in model pixels; at 0 they lie against it. */
    public int distance = 0;
    public int speedPercent = 100;
    public int strengthPercent = 100;
    /** How fast the wings spread and beat while falling; 100 = as fast as every other pose. */
    public int fallSpeedPercent = 40;
    /** How fast the wings come to rest after a sprint or a flight; 100 = as fast as every other pose. */
    public int stopSpeedPercent = 150;
    public int glowPercent = 100;
    /** Whether flames, snowflakes or glyphs come off the wings, for the styles that shed any. */
    public boolean showParticles = true;
    /** How many of them. */
    public int particlePercent = 100;

    /** The painted wings keep the colours they were painted in; off = {@link #palette}, as Cyber always does. */
    public boolean originalColors = true;
    /** The bones of the Vanilla Dragon run through the palette with its skin; otherwise they have {@link #boneColor}. */
    public boolean bonesFollowPalette = false;
    /** Close to the grey they have in the game. */
    public int boneColor = 0x999999;
    /** The dragon's skin shines; off = matte. */
    public boolean glossySkin = true;
    /** How fast the colours run through the blades; 0 lets them stand still. */
    public int chromaSpeedPercent = 100;
    /** The colours run from the tips to the back. */
    public boolean reversed = false;
    public WingPalette palette = WingPalette.RGB;
    /** The colours of {@link WingPalette#CUSTOM} as 0xRRGGBB, mixed into each other in this order. */
    public List<Integer> customColors = new ArrayList<>(List.of(0x19D3FF, 0xB14CFF));
    /** The single colour of {@link WingPalette#STATIC}. */
    public int staticColor = 0x19D3FF;
    /** Off = only the blades, without the core, its plate and the rods between them. */
    public boolean showCore = true;
    /** The light of a {@link WingStyle#lightsCore core} has its own colour and brightness; off = both are the wings'. Cyber's always has. */
    public boolean separateCoreLight = false;
    /** Its brightness then, whatever {@link #glowPercent} says; 0 = dark. */
    public int coreLightPercent = 100;
    /** The core runs through the palette with the blades; otherwise it keeps {@link #coreColor}. */
    public boolean coreFollowsPalette = false;
    public int coreColor = 0x1A9EFF;

    public boolean idleAnimation = true;
    public boolean walkAnimation = true;
    public boolean sprintAnimation = true;
    public boolean sneakAnimation = true;
    public boolean jumpAnimation = true;
    /** Flying wings stand slanted and row in small strokes. Off = they beat open both ways. */
    public boolean rowingFlight = true;
    /** Your own player is drawn floating above the ground instead of walking, see {@link HoverMode}. */
    public boolean hoverMode = false;

    /**
     * Rowing became the default after beta.23. Every config holds a value, so a chosen beat and an untouched one look the
     * same: only wings that are not worn get the new default, whoever wears a pair keeps the motion it has.
     */
    public void adoptRowingDefault() {
        if (!enabled) {
            rowingFlight = true;
        }
    }

    /** {@link #backAngle} kept inside the range the slider offers, whatever the config file says. */
    public int backAngle() {
        return Math.clamp(backAngle, MIN_BACK_ANGLE, MAX_BACK_ANGLE);
    }

    /** 0..1 */
    float opacity() {
        return Math.clamp(opacityPercent, 0, 100) / 100f;
    }

    public int sprintFold() {
        return Math.clamp(sprintFold, 0, MAX_SPRINT_FOLD);
    }

    public int height() {
        return Math.clamp(height, -MAX_HEIGHT, MAX_HEIGHT);
    }

    public int distance() {
        return Math.clamp(distance, 0, MAX_DISTANCE);
    }

    public int fallSpeed() {
        return Math.clamp(fallSpeedPercent, MIN_FALL_SPEED, MAX_FALL_SPEED);
    }

    public int stopSpeed() {
        return Math.clamp(stopSpeedPercent, MIN_STOP_SPEED, MAX_STOP_SPEED);
    }

    /** The chosen wings; an unknown name in the config file loads as null. */
    public WingStyle style() {
        return style == null ? WingStyle.CYBER : style;
    }

    /** The chosen palette; an unknown name in the config file loads as null and means RGB. */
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
