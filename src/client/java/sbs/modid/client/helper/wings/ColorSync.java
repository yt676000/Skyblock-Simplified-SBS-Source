/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import sbs.modid.client.core.config.SBSConfig;

/**
 * One clock for the running colours of everything worn from the wardrobe, for players who want wings, armour, back,
 * tail, head, light trail and footprints to be at the same place of the loop at the same moment. Without it each part has a clock of its own.
 *
 * <p>It runs at an even pace: walking hurries the parts' own clocks, but not all of them alike. The aura stays out of
 * it, because each of its particles starts at a random place of the loop. Render thread only.
 */
final class ColorSync {

    static final float SECONDS_PER_LOOP = 3;
    private static final ColorSync SHARED = new ColorSync();

    private float turn;
    private long lastUpdate;

    /** How far the colours have run at {@code nowNanos}: the shared clock where the player chose it, else {@code own}. */
    static float chroma(SBSConfig.WardrobeSettings wardrobe, float own, long nowNanos) {
        return wardrobe.syncColors
                ? SHARED.advance(wardrobe.syncSpeedPercent, wardrobe.syncReversed, nowNanos) : own;
    }

    /** Moves on by the time since the last call, whichever part made it, and returns the place in the loop, 0..1. */
    float advance(int speedPercent, boolean reversed, long nowNanos) {
        double seconds = lastUpdate == 0 ? 0 : Math.max(0, (nowNanos - lastUpdate) / 1e9);
        lastUpdate = nowNanos;
        double moved = turn + (reversed ? -seconds : seconds) / SECONDS_PER_LOOP * speedPercent / 100;
        turn = (float) (moved - Math.floor(moved));
        return turn;
    }
}
