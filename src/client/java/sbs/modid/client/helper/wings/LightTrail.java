/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/**
 * Where someone was in the last seconds: the points a light trail runs through, oldest first. It only remembers places it
 * was told; it looks nothing up. Points sit on a fixed grid of distance, so the frame rate does not change the shape, and
 * the newest one moves along with the wearer until it is far enough from the one before. Render thread only.
 */
final class LightTrail {

    static final int MAX_POINTS = 640;
    /** Blocks between two points. */
    static final float SPACING = 0.15f;
    /** A longer way between two frames was a teleport: no light is drawn across it. */
    static final float TELEPORT = 6;
    /** So much longer than its life a full trail can be; a point is only ever added with a frame, so a little late. */
    private static final double SPARE = 1.3;
    /** Below this the wearer stands still. */
    private static final double STILL = 1e-4;

    private final double[] x = new double[MAX_POINTS];
    private final double[] y = new double[MAX_POINTS];
    private final double[] z = new double[MAX_POINTS];
    /** Unit vector to the wearer's side there. */
    private final float[] sideX = new float[MAX_POINTS];
    private final float[] sideZ = new float[MAX_POINTS];
    /** When the wearer was there, in seconds. */
    private final double[] time = new double[MAX_POINTS];
    /** How far the wearer had come, in blocks. */
    private final double[] along = new double[MAX_POINTS];
    /** Whether nothing leads to this point from the one before. */
    private final boolean[] start = new boolean[MAX_POINTS];
    private int first;
    private int count;
    /** Of the last call of {@link #move}, in seconds. */
    private double lastMove;
    /** The next place begins a new piece. */
    private boolean broken = true;

    /**
     * The wearer is here now.
     *
     * @param yaw  of the body, in degrees
     * @param now  in seconds
     * @param life how long a point stays, in seconds
     */
    void move(double px, double py, double pz, float yaw, double now, float life) {
        expire(now, life);
        double before = lastMove;
        lastMove = now;
        double angle = Math.toRadians(yaw);
        float sx = (float) Math.cos(angle);
        float sz = (float) Math.sin(angle);
        if (count == 0 || broken) {
            add(px, py, pz, sx, sz, now, count == 0 ? 0 : along[at(count - 1)], true);
            broken = false;
            return;
        }
        int newest = at(count - 1);
        double step = distance(newest, px, py, pz);
        if (step < STILL) {
            return;
        }
        if (step > TELEPORT) {
            add(px, py, pz, sx, sz, now, along[newest], true);
            return;
        }
        // Few frames or a high speed: points between, so that what winds around the way stays round.
        int parts = (int) Math.ceil(step / SPACING);
        double fromX = x[newest];
        double fromY = y[newest];
        double fromZ = z[newest];
        for (int part = 1; part <= parts; part++) {
            double share = part / (double) parts;
            follow(fromX + (px - fromX) * share, fromY + (py - fromY) * share, fromZ + (pz - fromZ) * share, sx, sz,
                    before + (now - before) * share, life);
        }
    }

    private void follow(double px, double py, double pz, float sx, float sz, double now, float life) {
        int newest = at(count - 1);
        // Long lives and high speeds need wider gaps, or the oldest light would go out too early.
        boolean fixed = start[newest] || distance(newest, at(count - 2)) >= SPACING
                && now - time[at(count - 2)] >= life * SPARE / MAX_POINTS;
        if (fixed) {
            add(px, py, pz, sx, sz, now, along[newest] + distance(newest, px, py, pz), false);
        } else {
            set(newest, px, py, pz, sx, sz, now, along[at(count - 2)] + distance(at(count - 2), px, py, pz));
        }
    }

    /** The wearer leaves no light right now; what is there fades on. */
    void rest(double now, float life) {
        expire(now, life);
        broken = true;
    }

    void clear() {
        count = 0;
        broken = true;
    }

    private void expire(double now, float life) {
        while (count > 0 && now - time[first] >= life) {
            first = (first + 1) % MAX_POINTS;
            count--;
        }
    }

    private void add(double px, double py, double pz, float sx, float sz, double now, double way, boolean begins) {
        if (count == MAX_POINTS) {
            first = (first + 1) % MAX_POINTS;
            count--;
        }
        int slot = at(count++);
        set(slot, px, py, pz, sx, sz, now, way);
        start[slot] = begins;
    }

    private void set(int slot, double px, double py, double pz, float sx, float sz, double now, double way) {
        x[slot] = px;
        y[slot] = py;
        z[slot] = pz;
        sideX[slot] = sx;
        sideZ[slot] = sz;
        time[slot] = now;
        along[slot] = way;
    }

    private int at(int index) {
        return (first + index) % MAX_POINTS;
    }

    private double distance(int slot, int other) {
        return distance(slot, x[other], y[other], z[other]);
    }

    private double distance(int slot, double px, double py, double pz) {
        double dx = px - x[slot];
        double dy = py - y[slot];
        double dz = pz - z[slot];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    int count() {
        return count;
    }

    double x(int index) {
        return x[at(index)];
    }

    double y(int index) {
        return y[at(index)];
    }

    double z(int index) {
        return z[at(index)];
    }

    float sideX(int index) {
        return sideX[at(index)];
    }

    float sideZ(int index) {
        return sideZ[at(index)];
    }

    double along(int index) {
        return along[at(index)];
    }

    /** Whether a new piece begins here; always so for the oldest point, whose predecessor is gone. */
    boolean starts(int index) {
        return index == 0 || start[at(index)];
    }

    float age(int index, double now) {
        return (float) (now - time[at(index)]);
    }
}
