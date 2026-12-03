/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.model;

import sbs.modid.client.helper.rift.model.Certainty;

/**
 * What the Hotspot Radar's direction hint looks like on the wire, and how sure we are of it.
 *
 * <p>The item's lore says only that the ability "points towards the nearest fishing hotspot" - a
 * direction, no distance. What the client actually receives has <b>not been captured</b>: the
 * defaults below assume a straight trail of particles that starts near the player, of an unknown
 * type, and are tagged {@link Certainty#UNKNOWN}. {@code HotspotRadarProbe} logs every packet in the
 * window after a use; once that log names the type, fill in {@link #DEFAULT} and promote it.
 *
 * @param particleType  registry id of the trail particle ({@code minecraft:...}), or {@code null} to let
 *                      every type compete and keep the straightest line
 * @param minPoints     points a type group needs before it is fitted
 * @param maxPoints     cap per type group; later points are dropped
 * @param minLength     shortest trail (blocks, along the line) that gives a usable direction
 * @param maxResidual   largest RMS distance (blocks) of the points from the fitted line
 * @param originReach   furthest the fitted line may pass from the use position
 * @param certainty     where these numbers came from
 */
public record RadarSignature(String particleType, int minPoints, int maxPoints, double minLength,
                             double maxResidual, double originReach, Certainty certainty) {

    /** How long after a use its particles still belong to it (ms). The ability's cooldown is 2 s. */
    public static final long WINDOW_MS = 2_000L;

    /** Particles further than this from the use position are not collected (blocks). */
    public static final double REACH = 40.0;

    /** Unverified shape: any type, a straight trail of at least four points from near the player. */
    public static final RadarSignature DEFAULT =
            new RadarSignature(null, 4, 96, 2.5, 0.6, 4.0, Certainty.UNKNOWN);

    /** This signature with {@code type} pinned (blank keeps "any type"). */
    public RadarSignature withType(String type) {
        String pinned = type == null || type.isBlank() ? null : type.trim();
        return new RadarSignature(pinned, minPoints, maxPoints, minLength, maxResidual, originReach,
                certainty);
    }

    /** Whether particles of {@code type} may belong to the trail. */
    public boolean accepts(String type) {
        return particleType == null || particleType.equals(type);
    }
}
