/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.render;

import sbs.modid.client.dungeons.casing.model.CaseItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The reels of the case opening: one per item in the chest. They idle through the chest's possible
 * drops until {@link #spin}, then speed up and stop one after the other, each <b>exactly</b> on the
 * item that is really in the chest.
 *
 * <p>Pure maths, no Minecraft, so the landing can be tested. Positions are counted in cells: at
 * position {@code p} the cell with index {@code p} is centred in the window and higher indices follow
 * from above.
 *
 * <p>It never touches drop odds. The results are handed in; only the filler is random, weighted so
 * that common items pass by more often than rare ones.
 */
public final class SlotMachine {

    /** Different filler cells per reel before its strip repeats. */
    static final int STRIP_LENGTH = 40;
    /** Idle speed, about one item a second. */
    private static final double IDLE_CELLS_PER_MS = 0.0012;
    /** Cells a reel passes after the spin starts, more for each later reel. */
    private static final int SPIN_CELLS = 30;
    private static final int SPIN_CELLS_PER_REEL = 6;
    /** The first reel stops after this share of the spin time, the last one at its end. */
    private static final double FIRST_STOP = 0.55;

    /** How far a reel rolls past its result before it springs back, and the share of its time until then. */
    private static final double OVERSHOOT = 0.3;
    private static final double ROLL_SHARE = 0.82;
    /** How much longer the reel with a near miss takes, and how much of its time is the springing away. */
    static final long NEAR_MISS_MS = 2_400;
    static final long NEAR_MISS_SPRING_MS = 700;

    private final List<CaseItem> results;
    private final List<List<CaseItem>> strips = new ArrayList<>();
    private final double[] idleStart;
    private final double[] spinFrom;
    private final int[] target;
    private final long durationMs;
    private final long startMs;
    private long spunAt = -1;
    /** The reel that nearly gets {@link #nearItem}, or -1, and the item's place beside the result. */
    private int nearReel = -1;
    private CaseItem nearItem;
    private int nearSide;
    private boolean nearBig;

    /**
     * @param pools      what can land on each reel, the filler
     * @param results    what it does hold, one reel each
     * @param durationMs time from the spin to the last reel's stop, clamped to 1-6 s
     */
    public SlotMachine(List<List<CaseItem>> pools, List<CaseItem> results, long durationMs, long seed, long nowMs) {
        this.results = List.copyOf(results);
        this.durationMs = Math.max(1000, Math.min(6000, durationMs));
        this.startMs = nowMs;
        int reels = results.size();
        idleStart = new double[reels];
        spinFrom = new double[reels];
        target = new int[reels];
        Random random = new Random(seed);
        for (int reel = 0; reel < reels; reel++) {
            List<CaseItem> filler = pools.get(reel).isEmpty() ? this.results : pools.get(reel);
            List<CaseItem> strip = new ArrayList<>(STRIP_LENGTH);
            for (int i = 0; i < STRIP_LENGTH; i++) {
                strip.add(weightedPick(filler, random));
            }
            strips.add(strip);
            idleStart[reel] = random.nextInt(STRIP_LENGTH);
        }
    }

    private static CaseItem weightedPick(List<CaseItem> pool, Random random) {
        int total = 0;
        for (CaseItem item : pool) {
            total += item.reelWeight();
        }
        int roll = random.nextInt(total);
        for (CaseItem item : pool) {
            roll -= item.reelWeight();
            if (roll < 0) {
                return item;
            }
        }
        throw new IllegalStateException("weights do not add up");
    }

    public int reels() {
        return results.size();
    }

    public CaseItem result(int reel) {
        return results.get(reel);
    }

    /**
     * Lets a reel roll out slowly and stop one place beside an item that is <b>not</b> in the chest. The
     * result stays what it is; the reel takes {@link #NEAR_MISS_MS} longer.
     *
     * @param big    whether it is one of the rarest, for the full build-up
     * @param before whether the reel stops before the item reaches the payline, else just after it
     */
    public void nearMiss(int reel, CaseItem item, boolean big, boolean before) {
        if (spunAt < 0) {
            nearReel = reel;
            nearItem = item;
            nearBig = big;
            nearSide = before ? 1 : -1;
        }
    }

    public boolean nearMiss(int reel) {
        return reel == nearReel;
    }

    /** The reel with the near miss, or -1. */
    int nearReel() {
        return nearReel;
    }

    CaseItem missed() {
        return nearItem;
    }

    boolean nearBig() {
        return nearBig;
    }

    /** Milliseconds since the reel with the near miss began to spring away from the item; negative before. */
    long sinceMissed(long now) {
        return now - stopsAt(nearReel) + NEAR_MISS_SPRING_MS;
    }

    /** Whether this cell shows the item that was missed. */
    public boolean isMissed(int reel, int cell) {
        return spunAt >= 0 && reel == nearReel && cell == target[reel] + nearSide;
    }

    /** Starts the spin; ignored once it has started. */
    public void spin(long now) {
        if (spunAt >= 0) {
            return;
        }
        for (int reel = 0; reel < reels(); reel++) {
            spinFrom[reel] = position(reel, now);
            target[reel] = (int) Math.ceil(spinFrom[reel]) + SPIN_CELLS + SPIN_CELLS_PER_REEL * reel;
        }
        spunAt = now;
    }

    public boolean spinning() {
        return spunAt >= 0;
    }

    /** When a reel stops, or {@code Long.MAX_VALUE} before the spin. */
    long stopsAt(int reel) {
        if (spunAt < 0) {
            return Long.MAX_VALUE;
        }
        double share = reels() == 1 ? 1.0 : FIRST_STOP + (1.0 - FIRST_STOP) * reel / (reels() - 1);
        return spunAt + Math.round(durationMs * share) + (reel == nearReel ? NEAR_MISS_MS : 0);
    }

    public boolean stopped(int reel, long now) {
        return now >= stopsAt(reel);
    }

    /** Milliseconds since the last reel stopped, or -1 before that. */
    public long sinceFinished(long now) {
        long end = Math.max(stopsAt(reels() - 1), nearReel < 0 ? 0 : stopsAt(nearReel));
        return now >= end ? now - end : -1;
    }

    /** The reel's position in cells; a whole number, its result, once it has stopped. */
    public double position(int reel, long now) {
        if (spunAt < 0) {
            return idleStart[reel] + (now - startMs) * IDLE_CELLS_PER_MS;
        }
        if (stopped(reel, now)) {
            return target[reel];
        }
        double time = stopsAt(reel) - spunAt;
        double rollShare = reel == nearReel ? 1.0 - NEAR_MISS_SPRING_MS / time : ROLL_SHARE;
        double t = Math.max(0, now - spunAt) / time;
        if (t < rollShare) {
            double left = 1.0 - t / rollShare;
            return spinFrom[reel] + (target[reel] + OVERSHOOT - spinFrom[reel]) * (1.0 - Math.pow(left, reel == nearReel ? 5 : 3));
        }
        double spring = (t - rollShare) / (1.0 - rollShare);
        double left = 1.0 - spring;
        return target[reel] + OVERSHOOT * left * left * Math.cos(spring * Math.PI * 1.5);
    }

    /** Whether this cell is the one the reel stops on. */
    public boolean isResult(int reel, int cell) {
        return spunAt >= 0 && cell == target[reel];
    }

    public CaseItem cell(int reel, int cell) {
        if (isMissed(reel, cell)) {
            return nearItem;
        }
        return isResult(reel, cell) ? results.get(reel)
                : strips.get(reel).get(Math.floorMod(cell, STRIP_LENGTH));
    }
}
