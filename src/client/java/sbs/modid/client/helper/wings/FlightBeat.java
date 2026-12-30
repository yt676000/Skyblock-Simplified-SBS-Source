/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/**
 * The wing beat that holds a flying wearer in the air: down fast, up slower, harder and faster while climbing. Shared by
 * {@link WingAnimator} and {@link BakedRig}, so that all wings beat alike. It only moves wings, never a player.
 *
 * <p>In the plain motion the wings swing open both ways. While {@link WingStroke} takes over, the beat is calmer and the way
 * down is the longer one.
 *
 * <p>It fades in and out, and a beat is integrated, so taking off and landing never make the wings jump.
 */
final class FlightBeat {

    /** Share of a beat the way down takes. */
    private static final float DOWN = 0.42f;
    /** Beats per second and how much of the full stroke they use: climbing, holding the height, sinking. */
    private static final float[] RATES = {2.1f, 1.5f, 1.2f};
    private static final float[] EFFORTS = {1, 0.7f, 0.5f};
    /** Blocks per tick below which the wearer holds the height. */
    private static final float HOVER = 0.005f;
    /** The rowing motion's own share, and its speed beside the plain one. */
    private static final float ROW_DOWN = 0.58f;
    private static final float ROW_RATE = 0.72f;
    /** Share of the way down after which a paddle lies flat. */
    private static final float FACED_AT = 0.5f;
    private static final float EASE = 7;
    /** Changes between climbing, holding and sinking are slower than a beat, or they would show in it. */
    private static final float EFFORT_EASE = 3;

    private float share;
    private float effort = EFFORTS[0];
    private float rate = RATES[0];
    private float phase;
    private float strength = 1;
    /** 0..1, how far the rowing motion has taken over. */
    private float rowing;
    /** 1 = the wings beat, 0 = they stay where a beat begins. */
    private float beating = 1;

    /**
     * @param speed    of the beat, 1 as designed; 0 stops it
     * @param strength share of the full stroke, 1 as designed
     * @param rows     see {@link WingSettings#rowingFlight}
     * @param stop     how fast the beat ends after a flight, 1 as designed
     */
    void update(WingAnimator.Input in, float speed, float strength, boolean rows, float stop, float dt) {
        this.strength = strength;
        int does = in.verticalSpeed() > HOVER ? 0 : in.verticalSpeed() < -HOVER ? 2 : 1;
        if (in.flying() && share < 0.01f) {
            // Every flight begins with a full stroke down.
            phase = 0;
            effort = EFFORTS[0];
            rate = RATES[0];
        }
        share += ((in.flying() ? 1 : 0) - share) * (1 - (float) Math.exp(-EASE * (in.flying() ? 1 : stop) * dt));
        rowing += ((rows ? 1 : 0) - rowing) * (1 - (float) Math.exp(-EASE * dt));
        float ease = 1 - (float) Math.exp(-EFFORT_EASE * dt);
        effort += (EFFORTS[does] - effort) * ease;
        rate += (RATES[does] - rate) * ease;
        phase += dt * rate * speed * (1 - (1 - ROW_RATE) * rowing);
        phase -= (float) Math.floor(phase);
    }

    /** Lets the wings come to rest at the top of a beat, a pose they pass anyway, or beat again. */
    void rest(boolean rests, float dt) {
        beating += ((rests ? 0 : 1) - beating) * (1 - (float) Math.exp(-EASE * dt));
    }

    /** 0..1, how much of the beat is to be seen. */
    float beating() {
        return beating;
    }

    /** 0 to the strength, how far down the wing is, for a part that follows {@code lag} of a beat behind; 0 without a flight. */
    float down(float lag) {
        return beating * (1 - rowing) * share * effort * strength * 0.5f * (1 - (float) Math.cos(angle(lag)));
    }

    /** 0 to the strength, how fast the wing is on its way up. */
    float rising() {
        return beating * (1 - rowing) * share * effort * strength * Math.max(0, -(float) Math.sin(angle(0)));
    }

    /** 0..1, how strongly the wings row; holding the height takes nearly the whole stroke. */
    float row() {
        return rowing * share * Math.min(1, strength) * (0.7f + 0.3f * effort);
    }

    /** 0..1, where in its beat it is. */
    float phase() {
        return phase;
    }

    /** 0 at the top, 1 at the bottom, 2 at the top again. */
    float turn() {
        return (float) (angle(0) / Math.PI);
    }

    /** 0..1, how far down a rowing wing is. */
    float lowered(float lag) {
        return beating * 0.5f * (1 - (float) Math.cos(angle(lag)));
    }

    /**
     * 0..1, how flat a paddle lies on the air. After a drawing by the maintainer: on the way down it turns quickly and then
     * pushes with its whole face, on the way up it slowly stands up again and cuts through the air at the top.
     */
    float faced(float lag) {
        float low = lowered(lag);
        if (Math.sin(angle(lag)) < 0) {
            return low;
        }
        float way = Math.min(1, low / FACED_AT);
        return way * way * (3 - 2 * way);
    }

    /** 0..1..0 on the way up, 0 on the way down. */
    float gathered(float lag) {
        float up = (float) Math.sin(angle(lag));
        return up < 0 ? beating * up * up : 0;
    }

    /** -1..1, where the body is in its own up and down: the push lifts it, on the wings' way up it sinks again. */
    float bob() {
        return -beating * share * effort * Math.min(1, strength) * (float) Math.sin(angle(0));
    }

    /** 0 at the top, half a turn at the bottom. */
    private double angle(float lag) {
        float at = phase - lag;
        at -= (float) Math.floor(at);
        float down = DOWN + (ROW_DOWN - DOWN) * rowing;
        return Math.PI * (at < down ? at / down : 1 + (at - down) / (1 - down));
    }
}
