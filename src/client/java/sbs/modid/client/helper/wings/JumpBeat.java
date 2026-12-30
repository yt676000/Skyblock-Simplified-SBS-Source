/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;
/**
 * The two wing beats of a jump: a strong one at the take-off and a weaker one that catches the wearer shortly before the
 * ground. An ordinary jump is over before a slow first beat is, so the second one takes over from it, and it may ring out
 * after the landing. The joint is a {@link Hinge}, so nothing snaps at the change.
 */
final class JumpBeat {

    /** Of the second beat, beside the first one. */
    static final float LANDING = 0.5f;
    private static final float BEAT_SECONDS = 0.45f;
    private static final float LANDING_SECONDS = 0.35f;
    /** After a landing the poses stay as calm as in the air for so long, at a speed of 1. */
    private static final float SETTLE_SECONDS = 0.5f;
    /** Someone who runs touches the ground for one tick between two jumps. Shorter than this it is still one movement. */
    private static final float TOUCH_SECONDS = 0.2f;
    /** Slower than this it is a landing, not a touch. */
    private static final float RUNNING = 0.5f;
    private static final float TAKEOVER_SECONDS = 0.2f;
    private static final float STIFFNESS = 34;

    private final Hinge push = new Hinge(STIFFNESS);
    private final Hinge air = new Hinge(STIFFNESS / 3);
    private float first = 1;
    private float second = 1;
    /** 0..1, how much of the first beat the second one leaves. */
    private float left = 1;
    private float settling = SETTLE_SECONDS;
    private float rest;
    private boolean inAir;
    private boolean caught;
    /** Seconds on the ground since the last jump. */
    private float grounded = TOUCH_SECONDS;
    private boolean touching;

    /** @param speed of the beats, 1 as designed */
    void update(WingAnimator.Input in, boolean on, float speed, float dt) {
        boolean off = !in.onGround() && !in.flying();
        if (off && !inAir) {
            caught = false;
            if (on && in.verticalSpeed() > 0) {
                first = 0;
                left = 1;
            }
        }
        if (inAir && !caught && (in.onGround() || off && in.verticalSpeed() < 0 && in.landing())) {
            caught = true;
            if (on) {
                second = 0;
            }
        }
        if (inAir && in.onGround()) {
            settling = 0;
        }
        inAir = off;
        grounded = off ? 0 : Math.min(grounded + dt, TOUCH_SECONDS);
        touching = in.onGround() && !in.flying() && !in.sneaking() && in.walkSpeed() > RUNNING && grounded < TOUCH_SECONDS;
        settling = Math.min(settling + dt * speed, SETTLE_SECONDS);
        for (rest += dt; rest >= Hinge.STEP; rest -= Hinge.STEP) {
            first = Math.min(1, first + Hinge.STEP * speed / BEAT_SECONDS);
            second = Math.min(1, second + Hinge.STEP * speed / LANDING_SECONDS);
            if (caught) {
                left = Math.max(0, left - Hinge.STEP / TAKEOVER_SECONDS);
            }
            push.step(beat(first) * left + LANDING * beat(second));
            air.step(on && (off || second < 1) ? 1 : 0);
        }
    }

    private static float beat(float at) {
        return (float) Math.sin(Math.PI * at) * (1 - 0.4f * at);
    }

    /** 0 to about 0.8, how far the wings are pushed down. */
    float push() {
        return push.value();
    }

    /** 0..1, whether a jump is shown at all. */
    float air() {
        return air.value();
    }

    /**
     * Whether a runner only touches the ground between two jumps. The wings then stay as they are in the air: folding for
     * the run and opening again with every jump looked like a jitter.
     */
    boolean touching() {
        return touching;
    }

    boolean settling() {
        return settling < SETTLE_SECONDS;
    }
}
