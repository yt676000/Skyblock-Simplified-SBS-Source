/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import sbs.modid.client.combat.diana.model.DianaParticleData;

import java.util.ArrayList;
import java.util.List;

/**
 * Where along a read arrow the burrow can be: the ground under the arrow's line, column by column.
 *
 * <h2>Why columns and not the ray</h2>
 *
 * <p>The first version walked the fitted 3D ray and only accepted a block the ray itself passed
 * through. Arrows point at burrows 112 to 282 blocks away (yellow band, 2026-10-04 capture), and over
 * that distance the ray almost never meets the ground: a burrow on a hillside is above it, one in a
 * dip below it, and a pitch error of one degree is four blocks of height at 250 blocks. With the
 * whole Hub inside render distance there were no unloaded chunks left to fall back on, so a correctly
 * read arrow ended as "the arrow could not be read" on most digs.
 *
 * <p>So the line is followed on the flat, and every column it crosses inside the range is asked for
 * its ground - the topmost block that may hold a burrow. The arrow's pitch does not decide whether a
 * column qualifies; it only ranks them: a column whose ground sits close to the ray's height at that
 * distance comes first. Whether Hypixel aims the arrow's pitch at the burrow at all has not been
 * measured, which is exactly why the pitch is a preference and never a filter.
 *
 * <h2>Unloaded columns</h2>
 *
 * <p>A column in an unloaded chunk has no ground to read. It is still a candidate - the arrow's whole
 * purpose is pointing somewhere the player is not - placed at the ray's height and ranked behind a
 * good loaded match. {@link ArrowGuess} moves it onto the real ground once the chunk arrives.
 *
 * <p>Pure: the world is reached only through {@link Terrain}, so the search is testable without a
 * running client.
 */
public final class ArrowLanding {

    /** {@link Terrain#surface} answer for a column whose chunk is not loaded. */
    public static final int UNLOADED = Integer.MIN_VALUE;

    /** {@link Terrain#surface} answer for a loaded column with no ground a burrow could sit on. */
    public static final int NONE = Integer.MIN_VALUE + 1;

    /** Range used when the arrow's colour named no band. */
    static final double DEFAULT_MIN_RANGE = 4.0;

    /** Range used when the arrow's colour named no band. Matches the outermost band in the data. */
    static final double DEFAULT_MAX_RANGE = 600.0;

    /** Most candidates one arrow produces. More than this is a line, not a guess. */
    static final int MAX_CANDIDATES = 8;

    /**
     * Least horizontal distance between two candidates. Neighbouring columns of the same hillside
     * score almost the same; without spacing the whole chain would be one patch of ground.
     */
    static final double MIN_SPACING = 8.0;

    /**
     * Rank given to an unloaded column, as a height error per block of distance (about 3 degrees).
     * Behind a loaded column whose ground sits on the ray, ahead of one far above or below it.
     */
    static final double UNLOADED_SCORE = 0.05;

    /** Below this horizontal length the arrow points straight up or down and has no heading. */
    private static final double FLAT_EPSILON = 1.0E-3;

    /** The world, one column at a time. */
    @FunctionalInterface
    public interface Terrain {

        /**
         * The y of the block a burrow could be at in column {@code (x, z)}, or {@link #UNLOADED},
         * or {@link #NONE}.
         */
        int surface(int x, int z);
    }

    /**
     * What one search produced, with the counts the failure log needs to say why it was empty.
     *
     * @param candidates best first
     * @param columns    columns inside the range and the Hub box that were asked
     * @param unloaded   of those, how many were not loaded
     */
    public record Result(List<BlockPos> candidates, int columns, int unloaded) {
    }

    private ArrowLanding() {
    }

    /**
     * The candidates for an arrow starting at {@code origin} and pointing along {@code direction}.
     *
     * @param minRange closest a candidate may be to {@code origin}, horizontally
     * @param maxRange furthest a candidate may be from {@code origin}, horizontally
     * @param bounds   the Hub box; only its x and z are used. {@code null} or unusable means no box
     */
    public static Result search(Vec3 origin, Vec3 direction, double minRange, double maxRange,
                                DianaParticleData.Bounds bounds, Terrain terrain) {
        double flat = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        if (flat < FLAT_EPSILON || maxRange <= 0.0) {
            return new Result(List.of(), 0, 0);
        }
        double stepX = direction.x / flat;
        double stepZ = direction.z / flat;
        double rise = direction.y / flat;   // height gained per block travelled on the flat
        boolean boxed = bounds != null && bounds.usable();

        List<Scored> scored = new ArrayList<>();
        int columns = 0;
        int unloaded = 0;
        long lastColumn = Long.MIN_VALUE;
        int first = (int) Math.ceil(Math.max(1.0, minRange));
        for (int along = first; along <= maxRange; along++) {
            double x = origin.x + stepX * along;
            double z = origin.z + stepZ * along;
            if (boxed && (x < bounds.minX || x > bounds.maxX || z < bounds.minZ || z > bounds.maxZ)) {
                break;
            }
            int bx = (int) Math.floor(x);
            int bz = (int) Math.floor(z);
            long column = ((long) bx << 32) ^ (bz & 0xFFFFFFFFL);
            if (column == lastColumn) {
                continue;
            }
            lastColumn = column;
            columns++;

            double rayY = origin.y + rise * along;
            int ground = terrain.surface(bx, bz);
            if (ground == NONE) {
                continue;
            }
            if (ground == UNLOADED) {
                unloaded++;
                int y = boxed ? (int) Math.floor(clamp(rayY, bounds.minY, bounds.maxY)) : (int) Math.floor(rayY);
                scored.add(new Scored(new BlockPos(bx, y, bz), UNLOADED_SCORE, x, z));
                continue;
            }
            // The ray is compared with the top face of the ground block, where the arrow would sit.
            double error = Math.abs(ground + 1.0 - rayY) / along;
            scored.add(new Scored(new BlockPos(bx, ground, bz), error, x, z));
        }

        scored.sort((a, b) -> Double.compare(a.score, b.score));
        List<Scored> picked = new ArrayList<>(MAX_CANDIDATES);
        for (Scored candidate : scored) {
            if (picked.size() >= MAX_CANDIDATES) {
                break;
            }
            if (farFromAll(candidate, picked)) {
                picked.add(candidate);
            }
        }
        List<BlockPos> out = new ArrayList<>(picked.size());
        for (Scored candidate : picked) {
            out.add(candidate.pos);
        }
        return new Result(out, columns, unloaded);
    }

    private static boolean farFromAll(Scored candidate, List<Scored> picked) {
        double limit = MIN_SPACING * MIN_SPACING;
        for (Scored other : picked) {
            double dx = candidate.x - other.x;
            double dz = candidate.z - other.z;
            if (dx * dx + dz * dz < limit) {
                return false;
            }
        }
        return true;
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    /** One column's answer and its rank; lower ranks first. */
    private record Scored(BlockPos pos, double score, double x, double z) {
    }
}
