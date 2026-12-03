/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import java.util.List;

import sbs.modid.client.skills.fishing.model.RadarRay;

/**
 * Where several Hotspot Radar rays meet, on the x/z plane.
 *
 * <p>The point is the least-squares one: the spot whose summed squared perpendicular distance to
 * every ray's line is smallest. For two rays that is their crossing; each further ray refines it.
 * Height is left to the caller - the radar gives a heading, and a hotspot sits on the water.
 *
 * <p>A crossing is only as good as the angle between the rays. Two readings taken from nearly the same
 * spot, or straight in line with the hotspot, cross at a point that moves tens of blocks for a degree
 * of error, so a narrow spread is refused with {@link Kind#PARALLEL} - the player is asked to move
 * sideways - rather than turned into a confident wrong marker.
 */
public final class RayIntersect {

    /** Narrowest angle between two rays (degrees) that still gives a usable crossing. */
    static final double MIN_SPREAD_DEG = 8.0;

    /** A crossing further than this from the newest reading is a near-parallel artefact (blocks). */
    static final double MAX_RANGE = 400.0;

    /** How far behind a ray's origin the crossing may sit and still count as "in front" (blocks). */
    static final double BEHIND_SLACK = 2.0;

    /** With three or more rays, the most any one may miss the point by (degrees). */
    static final double MAX_MISFIT_DEG = 12.0;

    private RayIntersect() {
    }

    /** Why a set of rays did or did not give a point. */
    public enum Kind {
        /** A usable point. */
        OK,
        /** Fewer than two rays. */
        ONE_RAY,
        /** The rays are too close to parallel. */
        PARALLEL,
        /** The crossing is behind at least one ray. */
        BEHIND,
        /** The crossing is implausibly far away. */
        TOO_FAR,
        /** Three or more rays that do not agree on one point. */
        INCONSISTENT
    }

    /**
     * One solution.
     *
     * @param spread widest angle between any two of the rays, degrees (0 to 90)
     * @param misfit largest angle by which a ray misses the point, degrees
     */
    public record Fix(Kind kind, double x, double z, double spread, double misfit) {
        public boolean ok() {
            return kind == Kind.OK;
        }
    }

    /** Solves for the point the rays share; the last ray in the list is the newest. */
    public static Fix solve(List<RadarRay> rays) {
        int n = rays.size();
        if (n < 2) {
            return new Fix(Kind.ONE_RAY, Double.NaN, Double.NaN, 0.0, 0.0);
        }
        double spread = 0.0;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                spread = Math.max(spread, lineAngle(rays.get(i), rays.get(j)));
            }
        }
        if (spread < MIN_SPREAD_DEG) {
            return new Fix(Kind.PARALLEL, Double.NaN, Double.NaN, spread, 0.0);
        }
        // Normal equations: sum over rays of (I - u u^T) p = sum of (I - u u^T) o.
        double a = 0;
        double b = 0;
        double d = 0;
        double rx = 0;
        double rz = 0;
        for (RadarRay ray : rays) {
            double ux = ray.ux();
            double uz = ray.uz();
            double pxx = 1.0 - ux * ux;
            double pxz = -ux * uz;
            double pzz = 1.0 - uz * uz;
            a += pxx;
            b += pxz;
            d += pzz;
            rx += pxx * ray.x() + pxz * ray.z();
            rz += pxz * ray.x() + pzz * ray.z();
        }
        double det = a * d - b * b;
        if (Math.abs(det) < 1.0E-9) {
            return new Fix(Kind.PARALLEL, Double.NaN, Double.NaN, spread, 0.0);
        }
        double x = (d * rx - b * rz) / det;
        double z = (a * rz - b * rx) / det;

        double misfit = 0.0;
        for (RadarRay ray : rays) {
            if (ray.along(x, z) < -BEHIND_SLACK) {
                return new Fix(Kind.BEHIND, x, z, spread, 180.0);
            }
            misfit = Math.max(misfit, ray.angleTo(x, z));
        }
        RadarRay newest = rays.get(n - 1);
        if (Math.hypot(x - newest.x(), z - newest.z()) > MAX_RANGE) {
            return new Fix(Kind.TOO_FAR, x, z, spread, misfit);
        }
        if (n >= 3 && misfit > MAX_MISFIT_DEG) {
            return new Fix(Kind.INCONSISTENT, x, z, spread, misfit);
        }
        return new Fix(Kind.OK, x, z, spread, misfit);
    }

    /** Angle between the two rays' lines, ignoring direction: 0 to 90 degrees. */
    static double lineAngle(RadarRay r1, RadarRay r2) {
        double cos = Math.abs(r1.ux() * r2.ux() + r1.uz() * r2.uz());
        return Math.toDegrees(Math.acos(Math.min(1.0, cos)));
    }
}
