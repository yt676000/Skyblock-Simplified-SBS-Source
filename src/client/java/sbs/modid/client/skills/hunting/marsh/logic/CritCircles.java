/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.hunting.marsh.logic;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the circle an Invisibug draws with its crit particles.
 *
 * <p>From three particle captures (2026-12-28): one particle every 250 ms, always at the same height, on
 * a circle of radius 0.5, 20 degrees farther each time. Crits from a hit do none of that, so a run of
 * {@value #MIN_POINTS} particles that keeps to it is taken for an Invisibug. Pure.
 */
final class CritCircles {

    /** One second of particles: enough of the circle to know its middle. */
    static final int MIN_POINTS = 5;
    private static final int KEPT_POINTS = 9;
    /** 2 * 0.5 * sin(10 degrees) = 0.174 blocks from one particle to the next. */
    private static final double MIN_STEP = 0.12;
    private static final double MAX_STEP = 0.23;
    private static final double MAX_RISE = 0.05;
    private static final double MIN_RADIUS = 0.4;
    private static final double MAX_RADIUS = 0.6;
    /** Three particles missed, and the bug counts as gone. */
    private static final long LOST_MS = 1_000;
    private static final int MAX_RUNS = 64;

    private static final class Run {
        final List<Vec3> points = new ArrayList<>();
        long lastAt;
    }

    private final List<Run> runs = new ArrayList<>();

    void clear() {
        runs.clear();
    }

    void add(double x, double y, double z, long now) {
        runs.removeIf(run -> now - run.lastAt > LOST_MS);
        Vec3 point = new Vec3(x, y, z);
        for (Run run : runs) {
            if (continues(run.points.getLast(), point)) {
                run.points.add(point);
                run.lastAt = now;
                if (run.points.size() > KEPT_POINTS) {
                    run.points.removeFirst();
                }
                return;
            }
        }
        if (runs.size() < MAX_RUNS) {
            Run run = new Run();
            run.points.add(point);
            run.lastAt = now;
            runs.add(run);
        }
    }

    /** The middles of the circles being drawn right now. */
    List<Vec3> centres(long now) {
        List<Vec3> out = new ArrayList<>();
        for (Run run : runs) {
            if (run.points.size() >= MIN_POINTS && now - run.lastAt <= LOST_MS) {
                Vec3 centre = centre(run.points);
                if (centre != null) {
                    out.add(centre);
                }
            }
        }
        return out;
    }

    private static boolean continues(Vec3 last, Vec3 next) {
        double step = Math.hypot(next.x - last.x, next.z - last.z);
        return step >= MIN_STEP && step <= MAX_STEP && Math.abs(next.y - last.y) <= MAX_RISE;
    }

    /** The middle of the circle through the run, or null when the points are not on one. */
    private static Vec3 centre(List<Vec3> points) {
        Vec3 a = points.getFirst();
        Vec3 b = points.get(points.size() / 2);
        Vec3 c = points.getLast();
        double bx = b.x - a.x;
        double bz = b.z - a.z;
        double cx = c.x - a.x;
        double cz = c.z - a.z;
        double d = 2 * (bx * cz - bz * cx);
        if (Math.abs(d) < 1e-4) {
            return null;
        }
        double b2 = bx * bx + bz * bz;
        double c2 = cx * cx + cz * cz;
        double ux = (cz * b2 - bz * c2) / d;
        double uz = (bx * c2 - cx * b2) / d;
        Vec3 centre = new Vec3(a.x + ux, c.y, a.z + uz);
        for (Vec3 point : points) {
            double radius = Math.hypot(point.x - centre.x, point.z - centre.z);
            if (radius < MIN_RADIUS || radius > MAX_RADIUS) {
                return null;
            }
        }
        return centre;
    }
}
