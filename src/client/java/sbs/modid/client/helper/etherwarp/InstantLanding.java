/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.etherwarp;

/**
 * Where an Instant Transmission would put the player: a cell walk along the look ray that ends in
 * the last cell the body fits in. Pure geometry, so it is tested without a world.
 *
 * <p>The rules are the ones the pathfinder already uses ({@code docs/knowledge/pathfinder-teleport-cost.md}):
 * the hop stops at the first wall, is measured along the look line and lands centred in a block. The
 * exact cell Hypixel picks at an edge or on a slope is unverified; {@link TeleportGlide} logs the
 * prediction beside the real landing in Developer Mode, which is what settles it.
 */
public final class InstantLanding {

    /** Finer than a block's corner cut, so the walk does not skip a cell it only grazes. */
    private static final double STEP = 0.1;

    /** Whether a block position leaves room for the player (no collision shape). */
    @FunctionalInterface
    public interface Passable {
        boolean test(int x, int y, int z);
    }

    /** The cell the player's feet end up in. */
    public record Cell(int x, int y, int z) {
    }

    private InstantLanding() {
    }

    /**
     * @param eyeX  ray start, the player's eyes; {@code dirX..Z} is the normalised look vector
     * @param range reach in blocks
     * @return the feet cell, or {@code null} when the hop would not leave the current cell
     */
    public static Cell resolve(double eyeX, double eyeY, double eyeZ,
                               double dirX, double dirY, double dirZ, int range, Passable passable) {
        int startX = floor(eyeX);
        int startY = floor(eyeY);
        int startZ = floor(eyeZ);
        int x = startX;
        int y = startY;
        int z = startZ;
        int samples = (int) Math.round(range / STEP);
        for (int i = 1; i <= samples; i++) {
            double along = i * STEP;
            int nx = floor(eyeX + dirX * along);
            int ny = floor(eyeY + dirY * along);
            int nz = floor(eyeZ + dirZ * along);
            if (nx == x && ny == y && nz == z) {
                continue;
            }
            // The eye cell and the one below it: that is the space a standing player takes up.
            if (!passable.test(nx, ny, nz) || !passable.test(nx, ny - 1, nz)) {
                break;
            }
            x = nx;
            y = ny;
            z = nz;
        }
        return x == startX && y == startY && z == startZ ? null : new Cell(x, y - 1, z);
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
