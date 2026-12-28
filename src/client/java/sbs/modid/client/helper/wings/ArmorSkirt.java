/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

/**
 * How the plates at the waist move. They hang on the body, so they have to give way to the legs; they do so
 * only in part, because plates that copy a sprinting leg look glued to it. All angles are radians, forwards
 * is positive, and results are relative to the body. The points they turn around are in the model's blocks.
 */
final class ArmorSkirt {

    static final float LOIN_Y = 11.6f / 16;
    static final float LOIN_Z = -2.4f / 16;
    static final float HIP_X = 2f / 16;
    static final float HIP_Y = 12f / 16;

    private static final float LOIN_FOLLOWS = 0.72f;
    private static final float HIP_FOLLOWS = 0.62f;
    /** Sitting, the legs stay where they are, so the plates lie on them. */
    private static final float HIP_FOLLOWS_SEATED = 0.95f;
    private static final float HIP_LEAN = 0.6f;
    private static final float OUTWARDS = (float) Math.toRadians(4);
    private static final float CHAIN_SWAY = 0.05f;

    private ArmorSkirt() {
    }

    /** The front plate lies in front of both legs, so the one that is further forward decides. */
    static float loin(float rightLeg, float leftLeg, float lean) {
        return Math.max(0, Math.max(rightLeg, leftLeg)) * LOIN_FOLLOWS + lean;
    }

    static float hip(float leg, float lean, boolean seated) {
        return leg * (seated ? HIP_FOLLOWS_SEATED : HIP_FOLLOWS) + lean * HIP_LEAN;
    }

    static float outwards(float leg) {
        return OUTWARDS + Math.abs(leg) * 0.10f;
    }

    /** Chains hang straight down, but lie against the plate behind them once it swings forwards. */
    static float chain(float plate, float lean, float seconds) {
        return Math.max(0, lean - plate) + CHAIN_SWAY * (1 + (float) Math.sin(seconds * 2));
    }
}
