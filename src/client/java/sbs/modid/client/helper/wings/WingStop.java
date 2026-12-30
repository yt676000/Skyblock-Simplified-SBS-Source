/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/** Tells when wings come to rest after a sprint or a flight. The time in the air after it does not count. */
final class WingStop {

    /** Longer than the wings need, at the lowest speed too. */
    private static final float SECONDS = 1.5f;

    private float left;
    private boolean active;

    void update(WingAnimator.Input in, float dt) {
        boolean moving = in.sprinting() || in.flying();
        active = !moving && in.onGround() && !in.sneaking() && left > 0;
        if (moving) {
            left = SECONDS;
        } else if (in.onGround()) {
            left = Math.max(0, left - dt);
        }
    }

    boolean active() {
        return active;
    }
}
