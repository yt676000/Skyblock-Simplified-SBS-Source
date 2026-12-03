/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import sbs.modid.client.skills.fishing.model.RadarRay;
import sbs.modid.client.skills.fishing.model.RadarSignature;

/**
 * The particles of one Hotspot Radar use, and the ray they draw.
 *
 * <p>Points are only stored as they arrive ({@link #add}); the line is fitted once, by {@link #fit},
 * from the tick - never per packet. Each particle type is its own group, because the radar's type is
 * not known yet (see {@link RadarSignature}) and a fishing spot is full of other particles: splashes,
 * bubbles, other players' abilities. Every group with enough points is fitted with a principal-axis
 * line in 3D; a group qualifies when its points lie close to that line, the line is long enough and it
 * passes near the player. The straightest qualifying group wins.
 *
 * <p>Pure: no game types, so the whole rule is under test.
 */
public final class RadarTrail {

    /** Most particle types tracked per use; a crowded spot must not grow this without bound. */
    static final int MAX_GROUPS = 24;

    /** A flattened direction shorter than this is a trail going straight up or down - no heading. */
    private static final double MIN_HORIZONTAL = 0.3;

    private final RadarSignature signature;
    private final Map<String, List<double[]>> groups = new LinkedHashMap<>();
    private double ox;
    private double oy;
    private double oz;
    private long at;
    private int dropped;

    /** What one fit produced: a ray, or why there is none. */
    public record Fit(RadarRay ray, String reason) {
        public boolean ok() {
            return ray != null;
        }
    }

    public RadarTrail(RadarSignature signature) {
        this.signature = signature;
    }

    /** Starts a new use at the player's position; the previous use's points are discarded. */
    public void start(double x, double y, double z, long atMs) {
        groups.clear();
        ox = x;
        oy = y;
        oz = z;
        at = atMs;
        dropped = 0;
    }

    /** One particle. Ignored when out of reach, of a type the signature refuses, or over a cap. */
    public void add(String type, double x, double y, double z) {
        if (type == null || !signature.accepts(type)) {
            return;
        }
        double dx = x - ox;
        double dy = y - oy;
        double dz = z - oz;
        if (dx * dx + dy * dy + dz * dz > RadarSignature.REACH * RadarSignature.REACH) {
            return;
        }
        List<double[]> group = groups.get(type);
        if (group == null) {
            if (groups.size() >= MAX_GROUPS) {
                dropped++;
                return;
            }
            group = new ArrayList<>();
            groups.put(type, group);
        }
        if (group.size() >= signature.maxPoints()) {
            dropped++;
            return;
        }
        group.add(new double[] {x, y, z});
    }

    /** Points stored so far, over all groups. */
    public int size() {
        int n = 0;
        for (List<double[]> group : groups.values()) {
            n += group.size();
        }
        return n;
    }

    /** Particles refused by a cap. */
    public int dropped() {
        return dropped;
    }

    /** {@code type x n} per group, for the probe's summary line. */
    public String describe() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, List<double[]>> e : groups.entrySet()) {
            if (!out.isEmpty()) {
                out.append(", ");
            }
            out.append(e.getKey()).append(" x").append(e.getValue().size());
        }
        return out.isEmpty() ? "none" : out.toString();
    }

    /** Fits every group and returns the best ray, or the reason the best candidate was refused. */
    public Fit fit() {
        RadarRay best = null;
        String reason = "no particle type had " + signature.minPoints() + " points";
        for (Map.Entry<String, List<double[]>> e : groups.entrySet()) {
            if (e.getValue().size() < signature.minPoints()) {
                continue;
            }
            Fit fit = fitGroup(e.getKey(), e.getValue());
            if (fit.ok()) {
                if (best == null || fit.ray().residual() < best.residual()
                        || (fit.ray().residual() == best.residual() && fit.ray().points() > best.points())) {
                    best = fit.ray();
                }
            } else if (best == null) {
                reason = fit.reason();
            }
        }
        return best != null ? new Fit(best, "ok") : new Fit(null, reason);
    }

    /** The principal-axis line through one group, checked against the signature. */
    Fit fitGroup(String type, List<double[]> pts) {
        int n = pts.size();
        double cx = 0;
        double cy = 0;
        double cz = 0;
        for (double[] p : pts) {
            cx += p[0];
            cy += p[1];
            cz += p[2];
        }
        cx /= n;
        cy /= n;
        cz /= n;
        double sxx = 0;
        double sxy = 0;
        double sxz = 0;
        double syy = 0;
        double syz = 0;
        double szz = 0;
        for (double[] p : pts) {
            double x = p[0] - cx;
            double y = p[1] - cy;
            double z = p[2] - cz;
            sxx += x * x;
            sxy += x * y;
            sxz += x * z;
            syy += y * y;
            syz += y * z;
            szz += z * z;
        }
        double[] axis = principalAxis(sxx, sxy, sxz, syy, syz, szz);
        if (axis == null) {
            return new Fit(null, type + ": all points at one spot");
        }
        double ax = axis[0];
        double ay = axis[1];
        double az = axis[2];

        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        double sumSq = 0;
        for (double[] p : pts) {
            double x = p[0] - cx;
            double y = p[1] - cy;
            double z = p[2] - cz;
            double t = x * ax + y * ay + z * az;
            min = Math.min(min, t);
            max = Math.max(max, t);
            sumSq += Math.max(0.0, x * x + y * y + z * z - t * t);
        }
        double residual = Math.sqrt(sumSq / n);
        if (max - min < signature.minLength()) {
            return new Fit(null, type + ": trail only " + round(max - min) + " blocks long");
        }
        if (residual > signature.maxResidual()) {
            return new Fit(null, type + ": not a line (residual " + round(residual) + ")");
        }

        // Where the use position falls along the line, and how far off it.
        double px = ox - cx;
        double py = oy - cy;
        double pz = oz - cz;
        double s0 = px * ax + py * ay + pz * az;
        double offSq = Math.max(0.0, px * px + py * py + pz * pz - s0 * s0);
        if (Math.sqrt(offSq) > signature.originReach()) {
            return new Fit(null, type + ": line passes " + round(Math.sqrt(offSq)) + " blocks from the player");
        }
        // The trail leads away from the player: the end nearer the player is where it starts.
        if (Math.abs(s0 - min) > Math.abs(s0 - max)) {
            ax = -ax;
            ay = -ay;
            az = -az;
            s0 = -s0;
        }
        double horizontal = Math.hypot(ax, az);
        if (horizontal < MIN_HORIZONTAL) {
            return new Fit(null, type + ": trail is nearly vertical");
        }
        double ux = ax / horizontal;
        double uz = az / horizontal;
        double rx = cx + s0 * ax;
        double ry = cy + s0 * ay;
        double rz = cz + s0 * az;
        return new Fit(new RadarRay(rx, ry, rz, ux, uz, at, type, n, residual), "ok");
    }

    /**
     * The unit eigenvector of the largest eigenvalue of the symmetric 3x3 matrix, by power iteration;
     * {@code null} when the matrix is (near) zero. Seeded on the matrix's largest column, which can
     * never be orthogonal to the dominant axis unless the matrix is zero.
     */
    static double[] principalAxis(double sxx, double sxy, double sxz, double syy, double syz, double szz) {
        double[][] m = {{sxx, sxy, sxz}, {sxy, syy, syz}, {sxz, syz, szz}};
        int col = 0;
        double bestNorm = -1;
        for (int c = 0; c < 3; c++) {
            double norm = m[0][c] * m[0][c] + m[1][c] * m[1][c] + m[2][c] * m[2][c];
            if (norm > bestNorm) {
                bestNorm = norm;
                col = c;
            }
        }
        if (bestNorm < 1.0E-12) {
            return null;
        }
        double vx = m[0][col];
        double vy = m[1][col];
        double vz = m[2][col];
        for (int i = 0; i < 64; i++) {
            double nx = m[0][0] * vx + m[0][1] * vy + m[0][2] * vz;
            double ny = m[1][0] * vx + m[1][1] * vy + m[1][2] * vz;
            double nz = m[2][0] * vx + m[2][1] * vy + m[2][2] * vz;
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1.0E-15) {
                return null;
            }
            vx = nx / len;
            vy = ny / len;
            vz = nz / len;
        }
        return new double[] {vx, vy, vz};
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
