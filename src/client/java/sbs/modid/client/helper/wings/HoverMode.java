/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;
/**
 * "Hover mode": your own player is drawn floating a little above the ground on gently beating wings, its legs hanging still
 * even while it walks. It comes down for everything that has a posture of its own, such as a real jump.
 *
 * <p>It only says how the model is drawn. It never touches an entity, the camera, an input or a packet. Render thread only.
 */
final class HoverMode {

    private static final float HEIGHT = 0.3f;
    private static final float CLIMB_SECONDS = 0.7f;
    /** Off the ground for less than this is a step down, not a fall. */
    private static final float STEP_SECONDS = 0.2f;
    /** Blocks per tick above which leaving the ground is a jump. */
    private static final float JUMP_SPEED = 0.1f;
    private static final float MAX_STEP = 0.1f;
    /** Walk speed above which someone is on the way. */
    private static final float MOVING = 0.1f;

    private float risen;
    private float air;
    private long last;
    private WingAnimator.Gait gait = WingAnimator.Gait.IDLE;

    /** @param upright standing or walking on its own feet, not sneaking, swimming, riding or flying */
    void advance(boolean on, boolean upright, boolean onGround, float verticalSpeed, long nowNanos) {
        float step = last == 0 ? 0 : Math.clamp((nowNanos - last) / 1_000_000_000f, 0, MAX_STEP);
        last = nowNanos;
        air = onGround ? 0 : verticalSpeed > JUMP_SPEED ? STEP_SECONDS : Math.min(air + step, STEP_SECONDS);
        boolean up = on && upright && air < STEP_SECONDS;
        risen = Math.clamp(risen + (up ? step : -step) / CLIMB_SECONDS, 0, 1);
    }

    /** Takes over what the feet do: the wings no longer see it, but its animation can be switched off. */
    void follow(WingAnimator.Input real) {
        gait = real.walkSpeed() < MOVING ? WingAnimator.Gait.IDLE
                : real.sprinting() ? WingAnimator.Gait.SPRINT : WingAnimator.Gait.WALK;
    }

    /** 0..1, how far it has taken over. */
    float share() {
        return risen * risen * (3 - 2 * risen);
    }

    /** Blocks above where the player really is. */
    float height() {
        return HEIGHT * share();
    }

    /** What the wings see. */
    WingAnimator.Input input(WingAnimator.Input real) {
        float share = share();
        if (share <= 0) {
            return real;
        }
        boolean floats = air < STEP_SECONDS && share > 0.3f;
        return new WingAnimator.Input(real.walkSpeed() * (1 - share), real.sprinting() && !floats, real.sneaking(),
                real.onGround() && !floats, floats ? 0 : real.verticalSpeed(), real.flying() || floats && !real.sneaking(),
                real.landing(), floats && !real.sneaking() ? gait : null);
    }
}
