/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.visual.model;

import java.util.Arrays;

/**
 * The movement of a zoom: how a view gets from one magnification to the next, whether the key was
 * pressed, released or the wheel turned.
 *
 * <p><b>Magnification, not field of view.</b> What moves is the logarithm of the field-of-view factor.
 * Moving the factor itself looks linear and then lurches, however it is eased: going from 100 % to 90 %
 * of the view hardly shows, going from 20 % to 10 % doubles everything on screen.
 *
 * <p><b>Soft at both ends.</b> The value runs through {@link #STAGES} smoothing steps in a row, which
 * starts gently, never overshoots and arrives gently. A new goal in the middle of the movement - the key
 * released early, another wheel notch - bends the movement instead of starting it again.
 *
 * <p><b>Time-based, not frame-based.</b> A frame gap longer than {@link #MAX_STEP_MS} (alt-tab, a world
 * load) is clamped: the zoom carries on from where it was instead of snapping across the whole range.
 */
public final class ZoomTransition {

    /** Bounds of the configurable speed, in percent of the default rate. */
    public static final int MIN_SPEED = 10;
    public static final int MAX_SPEED = 400;

    private static final int STAGES = 4;

    /** Time constant of one stage at 100 % speed: a full zoom is through after about 300 ms. */
    private static final double STAGE_MS = 30.0;

    /** Longest frame gap that still counts as one step (see the class note). */
    private static final long MAX_STEP_MS = 100;

    /** The movement is computed in slices this short, so it looks the same at every frame rate. */
    private static final double SLICE_MS = 1.0;

    /** Closer than this to the goal is there: far below one pixel of difference. */
    private static final double ARRIVED = 5.0e-4;

    /** ln of the field-of-view factor behind each stage; the last one is on screen. 0 = normal view. */
    private final double[] stages = new double[STAGES];

    /** Wall clock of the previous {@link #advance}; 0 = no previous frame. */
    private long lastMs;

    /**
     * Moves one frame towards {@code goalFactor} and returns the field-of-view factor to render with.
     *
     * @param goalFactor   field-of-view multiplier to reach; {@code 1} is the normal view
     * @param speedPercent {@link #MIN_SPEED} to {@link #MAX_SPEED}; higher is faster
     */
    public float advance(float goalFactor, int speedPercent) {
        long now = System.currentTimeMillis();
        long elapsed = lastMs == 0 ? 0 : now - lastMs;
        lastMs = now;
        return step(goalFactor, elapsed, speedPercent);
    }

    float step(float goalFactor, long elapsedMs, int speedPercent) {
        double goal = Math.log(goalFactor);
        double time = Math.clamp(elapsedMs, 0, MAX_STEP_MS) * clampSpeed(speedPercent) / 100.0;
        double share = 1.0 - Math.exp(-SLICE_MS / STAGE_MS);
        for (double left = time; left > 0; left -= SLICE_MS) {
            double part = left >= SLICE_MS ? share : 1.0 - Math.exp(-left / STAGE_MS);
            double before = goal;
            for (int i = 0; i < STAGES; i++) {
                stages[i] += (before - stages[i]) * part;
                before = stages[i];
            }
        }
        boolean arrived = true;
        for (double stage : stages) {
            arrived &= Math.abs(stage - goal) < ARRIVED;
        }
        if (arrived) {
            Arrays.fill(stages, goal);
        }
        return (float) Math.exp(stages[STAGES - 1]);
    }

    /** Jumps straight to a factor, for when the animation is switched off. */
    public void snap(float factor) {
        Arrays.fill(stages, Math.log(factor));
        lastMs = 0;
    }

    public static int clampSpeed(int speedPercent) {
        return Math.clamp(speedPercent, MIN_SPEED, MAX_SPEED);
    }
}
