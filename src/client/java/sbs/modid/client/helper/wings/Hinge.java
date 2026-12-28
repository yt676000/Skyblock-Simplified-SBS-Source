/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;
/**
 * A joint with some weight behind it: it speeds up and slows down towards where it is driven, and never swings past it.
 * It moves in steps of a fixed length, so it looks the same at every frame rate.
 */
final class Hinge {

    static final float STEP = 1 / 240f;

    /** How fast it follows, per second. */
    private final float stiffness;
    private float value;
    private float speed;

    Hinge(float stiffness) {
        this.stiffness = stiffness;
    }

    /** One {@link #STEP} of a critically damped spring. */
    void step(float target) {
        float fade = (float) Math.exp(-stiffness * STEP);
        float off = value - target;
        float push = (speed + stiffness * off) * STEP;
        speed = (speed - stiffness * push) * fade;
        value = target + (off + push) * fade;
    }

    float value() {
        return value;
    }
}
