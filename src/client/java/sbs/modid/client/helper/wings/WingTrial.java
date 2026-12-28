/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/**
 * "Test jump" and "Test flight" of the wardrobe: jumps again and again, or takes off and hovers, until it is switched off
 * and has come down. Only the wardrobe's model shows it.
 *
 * <p>It only says how a model is drawn. It never touches an entity, an input or a packet. Render thread only.
 */
public final class WingTrial {

    public enum Kind { JUMP, FLIGHT }

    public static final float JUMP_CYCLE_SECONDS = 1.5f;
    public static final float JUMP_AIR_SECONDS = 0.6f;
    /** The part of a jump after which the ground is near, see {@link WingAnimator.Input#landing}. */
    public static final float JUMP_CATCH = 0.75f;
    /** Half a real jump, so the wing tips stay in the wardrobe's picture. */
    private static final float JUMP_HEIGHT = 0.6f;
    /** The model stands for a moment first, so that a trial always starts from the ground. */
    private static final float LEAD_SECONDS = 0.2f;
    private static final float CLIMB_SECONDS = 1.6f;
    /** Blocks per tick; only tells the wings whether the model climbs or sinks. */
    private static final float CLIMB_SPEED = 0.02f;
    /** How far every push of the wings lifts the hovering model, in blocks. */
    private static final float BOB_HEIGHT = 0.07f;
    /** Longer pauses (alt-tab, first person) are cut to this, so the model does not leap. */
    private static final float MAX_STEP = 0.1f;

    /** {@code null} for none. */
    private Kind kind;
    private float seconds;
    /** 0..1, how far the flying model has risen. */
    private float risen;
    /** Switched off, but still in the air. */
    private boolean ending;
    private long lastAdvance;

    public boolean on(Kind which) {
        return kind == which && !ending;
    }

    /** Whether there is something to show, also while it comes down. */
    public boolean active() {
        return kind != null;
    }

    public void toggle(Kind which) {
        if (kind == which) {
            ending = !ending;
            return;
        }
        kind = which;
        ending = false;
        seconds = 0;
        risen = 0;
    }

    public void stop() {
        kind = null;
    }

    /** Moves on to {@code nowNanos}; everyone who shows it may call this in the same frame. */
    public void advance(long nowNanos) {
        float step = lastAdvance == 0 ? 0 : Math.clamp((nowNanos - lastAdvance) / 1_000_000_000f, 0, MAX_STEP);
        lastAdvance = nowNanos;
        if (kind == Kind.JUMP) {
            seconds += step;
            if (ending && !inJump()) {
                kind = null;
            } else if (seconds >= LEAD_SECONDS + JUMP_CYCLE_SECONDS) {
                seconds = LEAD_SECONDS;
            }
        } else if (kind == Kind.FLIGHT) {
            risen = Math.clamp(risen + (ending ? -step : step) / CLIMB_SECONDS, 0, 1);
            if (ending && risen <= 0) {
                kind = null;
            }
        }
    }

    /** What the wings of someone who shows it see, while the legs do what they really do. */
    public WingAnimator.Input input(float walkSpeed, boolean sprinting, boolean sneaking) {
        if (kind == Kind.FLIGHT) {
            float vertical = ending ? -CLIMB_SPEED : risen < 1 ? CLIMB_SPEED : 0;
            return new WingAnimator.Input(walkSpeed, sprinting, sneaking, false, vertical, true);
        }
        boolean air = kind == Kind.JUMP && inJump();
        return new WingAnimator.Input(walkSpeed, sprinting, sneaking, !air, air ? jumpSpeed(jumped()) : 0, false,
                air && jumped() > JUMP_CATCH);
    }

    /**
     * How high above the ground the model is drawn, in blocks.
     *
     * @param bob see {@link WingAnimator#bob}
     */
    public float height(float bob) {
        if (kind == Kind.FLIGHT) {
            float share = risen * risen * (3 - 2 * risen);
            return share * (JUMP_HEIGHT + BOB_HEIGHT * bob);
        }
        return kind == Kind.JUMP && inJump() ? jumpHeight(jumped()) : 0;
    }

    private float jumped() {
        return (seconds - LEAD_SECONDS) / JUMP_AIR_SECONDS;
    }

    private boolean inJump() {
        return jumped() > 0 && jumped() < 1;
    }

    /** @param t 0 at the take-off, 1 at the landing */
    public static float jumpHeight(float t) {
        return JUMP_HEIGHT * 4 * t * (1 - t);
    }

    /** Blocks per tick, as in a real jump. */
    public static float jumpSpeed(float t) {
        return 0.42f * (1 - 2 * t);
    }
}
