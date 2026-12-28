/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.puzzle.logic;

import sbs.modid.client.dungeons.puzzle.model.WaterGrid;

import java.util.Arrays;

/**
 * Water running through a {@link WaterGrid}, tick by tick, with levers thrown while it flows. Pure:
 * no Minecraft type.
 *
 * <p>These are the vanilla fluid rules for one vertical plane: a cell acts 5 ticks after it or a
 * neighbour changed; water falls before it spreads, spreads 7 cells from a fall or the source, and
 * steers toward the nearest drop within {@link #SLOPE_FIND} cells beyond its neighbour. Water that is
 * already running keeps feeding itself after its reason to go that way is gone, which is why the order
 * and time of the levers matter. Checked against the 2026-12-28 capture: every one of its water maps
 * is reproduced cell for cell ({@code WaterSimTest}).
 */
public final class WaterSim {

    /** Ticks between a change and the water's answer to it. */
    static final int DELAY = 5;
    private static final int SLOPE_FIND = 4;
    private static final int NO_DROP = 1000;
    private static final byte SOURCE = 9;
    /** Falling water; 1-7 is water spreading sideways, 0 is dry. */
    private static final byte FALLING = 8;

    private final WaterGrid grid;
    private final byte[] water;
    /** Pending cells in the order they act; every delay is equal, so first in is first out. */
    private final int[] queue;
    private final int[] due;
    private final boolean[] pending;
    private int head;
    private int size;
    private int time;
    private int toggled;
    /** Wet outlet cells per colour. */
    private final int[] wetOutlets = new int[8];
    private int hit;
    private int hitAgain;

    /** A dry board with the given groups toggled since capture. */
    public WaterSim(WaterGrid grid, int toggled) {
        int n = grid.cells().length;
        this.grid = grid;
        this.toggled = toggled;
        water = new byte[n];
        queue = new int[n];
        due = new int[n];
        pending = new boolean[n];
    }

    /** An independent copy at the same moment. */
    public WaterSim(WaterSim from) {
        grid = from.grid;
        water = from.water.clone();
        queue = from.queue.clone();
        due = from.due.clone();
        pending = from.pending.clone();
        head = from.head;
        size = from.size;
        time = from.time;
        toggled = from.toggled;
        hit = from.hit;
        hitAgain = from.hitAgain;
        System.arraycopy(from.wetOutlets, 0, wetOutlets, 0, wetOutlets.length);
    }

    public int time() {
        return time;
    }

    public int toggled() {
        return toggled;
    }

    /** Colours whose outlet has been wet at any time, as a mask. */
    public int hit() {
        return hit;
    }

    /** Colours whose outlet went dry and was then wetted again. */
    public int hitAgain() {
        return hitAgain;
    }

    /** Whether nothing will change any more without another lever. */
    public boolean settled() {
        return size == 0;
    }

    public boolean wet(int cell) {
        return water[cell] != 0;
    }

    /** Puts the source block in place. */
    public void start() {
        set(grid.source(), SOURCE);
    }

    /** Switches one lever group now. */
    public void toggle(int group) {
        int before = toggled;
        toggled ^= 1 << group;
        for (int cell = 0; cell < water.length; cell++) {
            boolean open = grid.open(cell, toggled);
            if (open == grid.open(cell, before)) {
                continue;
            }
            if (!open && water[cell] != 0) {
                store(cell, (byte) 0);
            }
            wakeNeighbours(cell);
        }
    }

    /** Runs until the given tick, inclusive. */
    public void runTo(int tick) {
        while (size > 0 && due[head] <= tick) {
            int cell = queue[head];
            time = due[head];
            head = head + 1 == queue.length ? 0 : head + 1;
            size--;
            pending[cell] = false;
            act(cell);
        }
        time = Math.max(time, tick);
    }

    /** A key for "the future is the same from here", ignoring the clock. */
    public Key key() {
        byte[] k = new byte[water.length + 2 + size * 3];
        System.arraycopy(water, 0, k, 0, water.length);
        k[water.length] = (byte) toggled;
        k[water.length + 1] = (byte) hit;
        int at = water.length + 2;
        for (int i = 0; i < size; i++) {
            int slot = (head + i) % queue.length;
            k[at++] = (byte) queue[slot];
            k[at++] = (byte) (queue[slot] >> 8);
            k[at++] = (byte) (due[slot] - time);
        }
        return new Key(k, Arrays.hashCode(k));
    }

    /** See {@link #key()}. */
    public record Key(byte[] bytes, int hash) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Key k && hash == k.hash && Arrays.equals(bytes, k.bytes);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    private void act(int cell) {
        if (water[cell] == 0) {
            return;
        }
        if (water[cell] != SOURCE) {
            byte now = fed(cell);
            if (now != water[cell]) {
                set(cell, now);
            }
            if (now == 0) {
                return;
            }
        }
        spread(cell);
    }

    private void spread(int cell) {
        int below = cell - grid.width();
        if (open(below)) {
            if (water[below] != FALLING) {
                set(below, FALLING);
            }
            return;
        }
        if (water[cell] == 1) {
            return;
        }
        int left = drop(cell, -1);
        int right = drop(cell, 1);
        if (left <= right) {
            flowInto(neighbour(cell, -1));
        }
        if (right <= left) {
            flowInto(neighbour(cell, 1));
        }
    }

    private void flowInto(int cell) {
        if (cell >= 0 && open(cell) && water[cell] == 0) {
            byte level = fed(cell);
            if (level != 0) {
                set(cell, level);
            }
        }
    }

    /** Steps past the neighbour on that side to its nearest drop. */
    private int drop(int cell, int side) {
        int at = cell;
        for (int step = 0; step <= SLOPE_FIND; step++) {
            at = neighbour(at, side);
            if (at < 0 || !open(at) || water[at] == SOURCE) {
                return step == 0 ? NO_DROP + 1 : NO_DROP;
            }
            if (open(at - grid.width())) {
                return step;
            }
        }
        return NO_DROP;
    }

    /** What the cells around this one keep it filled to. */
    private byte fed(int cell) {
        int above = cell + grid.width();
        if (above < water.length && water[above] != 0) {
            return FALLING;
        }
        int best = 0;
        for (int side = -1; side <= 1; side += 2) {
            int n = neighbour(cell, side);
            if (n >= 0) {
                best = Math.max(best, Math.min(water[n], FALLING));
            }
        }
        return (byte) Math.max(0, best - 1);
    }

    private int neighbour(int cell, int side) {
        int x = cell % grid.width() + side;
        return x < 0 || x >= grid.width() ? -1 : cell + side;
    }

    private boolean open(int cell) {
        return cell >= 0 && grid.open(cell, toggled);
    }

    private void set(int cell, byte level) {
        store(cell, level);
        if (level != 0) {
            schedule(cell);
        }
        wakeNeighbours(cell);
    }

    private void store(int cell, byte level) {
        int color = grid.outletColor()[cell];
        if (color >= 0 && (water[cell] == 0) != (level == 0)) {
            int bit = 1 << color;
            if (level == 0) {
                wetOutlets[color]--;
            } else if (wetOutlets[color]++ == 0) {
                hitAgain |= hit & bit;
                hit |= bit;
            }
        }
        water[cell] = level;
    }

    private void wakeNeighbours(int cell) {
        wake(neighbour(cell, -1));
        wake(neighbour(cell, 1));
        wake(cell - grid.width());
        wake(cell + grid.width());
    }

    private void wake(int cell) {
        if (cell >= 0 && cell < water.length && water[cell] != 0) {
            schedule(cell);
        }
    }

    private void schedule(int cell) {
        if (!pending[cell]) {
            pending[cell] = true;
            int slot = (head + size++) % queue.length;
            queue[slot] = cell;
            due[slot] = time + DELAY;
        }
    }
}
