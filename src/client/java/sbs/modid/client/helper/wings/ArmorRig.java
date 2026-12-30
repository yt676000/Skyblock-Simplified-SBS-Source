/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

/** The armour's colours in the current frame. Reused every frame. Render thread only. */
public final class ArmorRig {

    static final int HUES = 256;
    /** Of the four fields of the tint texture; the same numbers as in make_wings.py. */
    private static final float[] SATURATION = {0.95f, 0.7f, 0.4f, 0.12f};
    static final int FIELDS = SATURATION.length;
    private static final float SECONDS_PER_LOOP = 4;

    final ArmorKind kind;
    final ArmorMesh mesh;
    ArmorSettings settings;
    /** 0..256 */
    int light;
    /** Seconds, for the sway of the chains. */
    float time;
    /** How far the colours have run, in 1/{@link #HUES} of the loop. */
    int chromaShift;
    /** 0xRRGGBB for each field and hue: every corner needs one, so they are mixed once per frame. */
    final int[] tints = new int[FIELDS * HUES];

    private final int[] colors = new int[WingPalette.MAX_CUSTOM_COLORS];
    float chroma;
    private long lastUpdate;

    ArmorRig(ArmorKind kind, ArmorMesh mesh) {
        this.kind = kind;
        this.mesh = mesh;
    }

    void update(ArmorSettings settings, long nowNanos) {
        float seconds = lastUpdate == 0 ? 0 : Math.min((nowNanos - lastUpdate) / 1_000_000_000f, 0.1f);
        lastUpdate = nowNanos;
        this.settings = settings;
        time = (time + seconds) % 3600;
        light = Math.round(256 * Math.clamp(settings.glowPercent / 100f, 0, 1));
        if (settings.originalColors) {
            return;
        }
        float step = seconds / SECONDS_PER_LOOP * settings.chromaSpeedPercent / 100f;
        chroma = (chroma + (settings.reversed ? -step : step)) % 1;
        showChroma(chroma);
        int count = settings.palette().fill(settings, colors);
        for (int field = 0; field < FIELDS; field++) {
            for (int hue = 0; hue < HUES; hue++) {
                tints[field * HUES + hue] = WingPalette.sample(colors, count, hue / (float) HUES,
                        SATURATION[field], 1) & 0xFFFFFF;
            }
        }
    }

    /** Puts the colours at {@code chroma}, 0..1 of the loop, instead of where their own clock is. */
    void showChroma(float chroma) {
        chromaShift = Math.round(chroma * HUES);
    }

    /** Colour for a corner, without the shade of its quad. */
    int tint(int field, int hue) {
        return tints[field * HUES + (hue - chromaShift & HUES - 1)];
    }
}
