/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.model;

/**
 * One Hotspot Radar reading: where it was taken and which way it pointed, flattened to the x/z plane.
 * The hotspot is somewhere along {@code origin + t * (ux, uz)} for some {@code t > 0}.
 *
 * @param x          origin x (the point on the fitted trail closest to the player)
 * @param y          origin y, for drawing only
 * @param z          origin z
 * @param ux         unit direction, x component
 * @param uz         unit direction, z component
 * @param at         when the radar was used (ms)
 * @param type       particle type the trail was fitted from, for the log
 * @param points     how many particles the fit used
 * @param residual   RMS distance of those particles from the line (blocks)
 */
public record RadarRay(double x, double y, double z, double ux, double uz, long at, String type,
                       int points, double residual) {

    /** Signed distance along the ray to the foot of the perpendicular from {@code (px, pz)}. */
    public double along(double px, double pz) {
        return (px - x) * ux + (pz - z) * uz;
    }

    /** Perpendicular distance from {@code (px, pz)} to the ray's line. */
    public double off(double px, double pz) {
        return Math.abs((px - x) * uz - (pz - z) * ux);
    }

    /**
     * Angle in degrees between this ray's direction and the direction from its origin to
     * {@code (px, pz)}; 180 for a point behind it, 0 for a point on it.
     */
    public double angleTo(double px, double pz) {
        double dx = px - x;
        double dz = pz - z;
        double len = Math.hypot(dx, dz);
        if (len < 1.0E-9) {
            return 0.0;
        }
        double cos = Math.max(-1.0, Math.min(1.0, (dx * ux + dz * uz) / len));
        return Math.toDegrees(Math.acos(cos));
    }
}
