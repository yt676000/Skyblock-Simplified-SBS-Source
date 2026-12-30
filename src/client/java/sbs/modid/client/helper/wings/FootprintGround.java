/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the place for a footprint on ground made of boxes, and cuts the print to what is really there: nothing hangs over an
 * edge and nothing sticks in the next stair. All lengths in blocks. Runs once per step, not per frame.
 */
final class FootprintGround {

    /** Around a print, half its width and half its length: of the whole picture, and of the sole alone. */
    static final double HALF_WIDTH = 64 / 12.0 / 2 / 16;
    static final double HALF_LENGTH = 84 / 12.0 / 2 / 16;
    private static final double SOLE_WIDTH = 1.6 / 16;
    private static final double SOLE_LENGTH = 2.8 / 16;
    /** As far as a player steps up or down without jumping. */
    static final double STEP = 0.6;
    /** The foot is drawn back from an edge by so many pixels at most. */
    private static final int MAX_SHIFT = 4;
    private static final int DIRECTIONS = 8;
    /** Share of the sole that has to stand on something, and the share with which no better place is looked for. */
    private static final double ENOUGH = 0.6;
    private static final double GOOD = 0.85;
    /** What stands on the ground and begins lower than this above it covers it. */
    private static final double COVERS = 2 / 16.0;
    private static final double SAME = 1e-4;

    /** How far from the player's foot a box can still matter. */
    static final double REACH = Math.hypot(HALF_WIDTH, HALF_LENGTH) + MAX_SHIFT / 16.0;

    /** A solid box: from and to on each axis. */
    record Box(double x0, double x1, double y0, double y1, double z0, double z1) {
        private boolean holds(double x, double z) {
            return x > x0 && x < x1 && z > z0 && z < z1;
        }
    }

    /** Where a print lies. Each of the {@code pieces} is a convex outline: x, z, x, z ... in the world. */
    record Place(double x, double y, double z, List<double[]> pieces) {}

    private FootprintGround() {
    }

    /**
     * @param y       of the player's feet
     * @param forward unit vector to where the player faces, x and z
     * @return {@code null} where a foot finds no hold
     */
    static Place find(List<Box> boxes, double x, double y, double z, double forwardX, double forwardZ) {
        double best = 0;
        double bestX = 0;
        double bestY = 0;
        double bestZ = 0;
        for (int shift = 0; shift <= MAX_SHIFT && best < GOOD; shift++) {
            for (int k = 0; k < (shift == 0 ? 1 : DIRECTIONS); k++) {
                double angle = Math.PI * 2 * k / DIRECTIONS;
                double px = x + shift / 16.0 * Math.cos(angle);
                double pz = z + shift / 16.0 * Math.sin(angle);
                double top = Double.NEGATIVE_INFINITY;
                for (Box box : boxes) {
                    if (box.holds(px, pz) && box.y1 <= y + STEP + SAME) {
                        top = Math.max(top, box.y1);
                    }
                }
                if (top < y - STEP) {
                    continue;
                }
                double share = 0;
                for (double[] piece : cut(boxes, px, top, pz, forwardX, forwardZ, SOLE_WIDTH, SOLE_LENGTH)) {
                    share += area(piece);
                }
                share /= 4 * SOLE_WIDTH * SOLE_LENGTH;
                if (share > best + 1e-6) {
                    best = share;
                    bestX = px;
                    bestY = top;
                    bestZ = pz;
                }
            }
        }
        if (best < ENOUGH) {
            return null;
        }
        return new Place(bestX, bestY, bestZ, cut(boxes, bestX, bestY, bestZ, forwardX, forwardZ, HALF_WIDTH, HALF_LENGTH));
    }

    /** The parts of a turned rectangle that lie on ground of height {@code y} with nothing on it. */
    private static List<double[]> cut(List<Box> boxes, double x, double y, double z, double forwardX, double forwardZ,
                                      double halfWidth, double halfLength) {
        double[] whole = new double[8];
        double lowX = Double.POSITIVE_INFINITY;
        double highX = Double.NEGATIVE_INFINITY;
        double lowZ = Double.POSITIVE_INFINITY;
        double highZ = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++) {
            double side = i == 0 || i == 3 ? -halfWidth : halfWidth;
            double ahead = i < 2 ? -halfLength : halfLength;
            whole[i * 2] = x - forwardZ * side + forwardX * ahead;
            whole[i * 2 + 1] = z + forwardX * side + forwardZ * ahead;
            lowX = Math.min(lowX, whole[i * 2]);
            highX = Math.max(highX, whole[i * 2]);
            lowZ = Math.min(lowZ, whole[i * 2 + 1]);
            highZ = Math.max(highZ, whole[i * 2 + 1]);
        }
        List<Box> on = new ArrayList<>();
        List<Box> over = new ArrayList<>();
        List<Double> linesX = new ArrayList<>(List.of(lowX, highX));
        List<Double> linesZ = new ArrayList<>(List.of(lowZ, highZ));
        for (Box box : boxes) {
            if (box.x0 >= highX || box.x1 <= lowX || box.z0 >= highZ || box.z1 <= lowZ) {
                continue;
            }
            if (Math.abs(box.y1 - y) < SAME) {
                on.add(box);
            } else if (box.y1 > y && box.y0 < y + COVERS) {
                over.add(box);
            } else {
                continue;
            }
            linesX.add(Math.clamp(box.x0, lowX, highX));
            linesX.add(Math.clamp(box.x1, lowX, highX));
            linesZ.add(Math.clamp(box.z0, lowZ, highZ));
            linesZ.add(Math.clamp(box.z1, lowZ, highZ));
        }
        linesX.sort(null);
        linesZ.sort(null);
        List<double[]> pieces = new ArrayList<>();
        for (int i = 1; i < linesX.size(); i++) {
            double x0 = linesX.get(i - 1);
            double x1 = linesX.get(i);
            for (int j = 1; j < linesZ.size() && x1 - x0 > SAME; j++) {
                double z0 = linesZ.get(j - 1);
                double z1 = linesZ.get(j);
                double midX = (x0 + x1) / 2;
                double midZ = (z0 + z1) / 2;
                if (z1 - z0 <= SAME || on.stream().noneMatch(box -> box.holds(midX, midZ))
                        || over.stream().anyMatch(box -> box.holds(midX, midZ))) {
                    continue;
                }
                double[] piece = clip(clip(clip(clip(whole, 0, x0, 1), 0, x1, -1), 1, z0, 1), 1, z1, -1);
                if (piece.length >= 6) {
                    pieces.add(piece);
                }
            }
        }
        return pieces;
    }

    /** Keeps the side of the outline where {@code sign * (coordinate - limit)} is not negative. */
    private static double[] clip(double[] outline, int axis, double limit, int sign) {
        int points = outline.length / 2;
        double[] kept = new double[outline.length + 4];
        int count = 0;
        for (int i = 0; i < points; i++) {
            int from = (i + points - 1) % points * 2;
            int to = i * 2;
            double before = sign * (outline[from + axis] - limit);
            double here = sign * (outline[to + axis] - limit);
            if (before >= 0 != here >= 0) {
                double share = before / (before - here);
                kept[count++] = outline[from] + (outline[to] - outline[from]) * share;
                kept[count++] = outline[from + 1] + (outline[to + 1] - outline[from + 1]) * share;
            }
            if (here >= 0) {
                kept[count++] = outline[to];
                kept[count++] = outline[to + 1];
            }
        }
        return java.util.Arrays.copyOf(kept, count);
    }

    static double area(double[] outline) {
        double sum = 0;
        for (int i = 0; i < outline.length; i += 2) {
            int next = (i + 2) % outline.length;
            sum += outline[i] * outline[next + 1] - outline[i + 1] * outline[next];
        }
        return Math.abs(sum) / 2;
    }

    /** Whether a point lies on one of the pieces. */
    static boolean covered(List<double[]> pieces, double x, double z) {
        for (double[] outline : pieces) {
            boolean left = true;
            boolean right = true;
            for (int i = 0; i < outline.length; i += 2) {
                int next = (i + 2) % outline.length;
                double turn = (outline[next] - outline[i]) * (z - outline[i + 1])
                        - (outline[next + 1] - outline[i + 1]) * (x - outline[i]);
                left &= turn >= -1e-9;
                right &= turn <= 1e-9;
            }
            if (left || right) {
                return true;
            }
        }
        return false;
    }
}
