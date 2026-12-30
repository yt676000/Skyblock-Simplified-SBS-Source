/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.List;

/**
 * What stands on the footprints: flames, ice crystals and blossoms. Built anew each frame from the print's age, in model
 * pixels on the print's own axes: x to the outer side of a right foot, y to the toes, z up. Render thread only.
 */
final class FootprintShapes {

    /** The highest a part reaches above the ground, for the tests. */
    static final float HIGHEST = 3.6f;
    /** A tone beyond the kind's three colours: the yellow middle of a blossom. */
    static final float YELLOW = 2;
    private static final float TAU = (float) (Math.PI * 2);

    /** Where a flame stands and how high it is: x, y, height. */
    private static final float[][] FLAMES = {{-0.75f, 1.7f, 1.5f}, {0.45f, 2.1f, 2.2f}, {0.85f, 0.7f, 1.7f}, {-0.5f, 0.55f, 2},
            {0.15f, 1.25f, 1.2f}, {0.35f, -1.45f, 1.9f}, {-0.4f, -2.05f, 1.4f}};
    private static final float[] FLAME_RISE = {0, 0.2f, 0.5f, 0.78f, 1};
    private static final float[] FLAME_WIDTH = {0.30f, 0.43f, 0.34f, 0.14f, 0.01f};
    private static final float[] CORE_RISE = {0, 0.3f, 0.7f, 1};
    private static final float[] CORE_WIDTH = {0.17f, 0.23f, 0.11f, 0.01f};
    private static final int FLAME_SIDES = 5;
    private static final int CORE_SIDES = 3;
    private static final int SPARKS = 3;

    /** On the edge of the sole: x, y, the way out x, y, and the height. */
    private static final float[][] CRYSTALS = {{0.451f, 2.459f, 0.490f, 0.871f, 1.45f}, {1.333f, 0.969f, 1, 0.015f, 0.95f},
            {1.203f, 0.309f, 0.918f, -0.396f, 1.7f}, {0.631f, -0.360f, 0.518f, -0.855f, 0.8f},
            {0.335f, -0.540f, 0.694f, -0.720f, 1.25f}, {-0.499f, -2.550f, -0.259f, -0.966f, 1.6f},
            {-0.325f, -0.507f, -0.632f, -0.775f, 0.75f}, {-0.844f, -0.108f, -0.761f, -0.649f, 1.35f},
            {-1.094f, 0.289f, -0.910f, -0.414f, 0.9f}, {-1.166f, 1.872f, -0.937f, 0.348f, 1.5f}};
    private static final int CRYSTAL_SIDES = 6;
    /** Crystals lean outwards only so far that they stay above their own block's print. */
    private static final float CRYSTAL_REACH = 1.95f;

    /** x, y, length of a petal, and when it opens. */
    private static final float[][] BLOSSOMS = {{0.10f, 1.25f, 1.35f, 0}, {-0.05f, -1.75f, 0.95f, 0.05f},
            {1.05f, -0.25f, 0.62f, 0.09f}, {-1.15f, 0.15f, 0.55f, 0.12f}};
    private static final int PETALS = 5;
    private static final float[] PETAL_ALONG = {0.06f, 0.35f, 0.68f, 1};
    private static final float[] PETAL_WIDTH = {0.16f, 0.40f, 0.50f, 0.30f};
    private static final int PETAL_LINES = 3;
    private static final int MIDDLE_SIDES = 5;

    private static final float[][][] ROOTS = {FLAMES, CRYSTALS, BLOSSOMS};

    /** Takes the parts, one lattice of corners after the other. */
    interface Sink {
        /**
         * @param closed whether the last column is joined to the first; then its outside is seen
         * @param points x, y, z of the corners row by row, reused afterwards
         * @param tones  0 deep, 0.5 middle, 1 bright, or {@link #YELLOW}
         * @param alphas 0..1
         */
        void lattice(int rows, int columns, boolean closed, float[] points, float[] tones, float[] alphas);
    }

    // Scratch of one lattice.
    private static final int MOST_CORNERS = 32;
    private static final float[] POINTS = new float[MOST_CORNERS * 3];
    private static final float[] TONES = new float[MOST_CORNERS];
    private static final float[] ALPHAS = new float[MOST_CORNERS];

    private FootprintShapes() {
    }

    /** By kind, one bit for each part that has ground under it: nothing may burn or grow in the air beside an edge. */
    static int[] standing(FootprintGround.Place place, int side, double forwardX, double forwardZ) {
        int[] masks = new int[ROOTS.length];
        List<double[]> pieces = place.pieces();
        for (int kind = 0; kind < ROOTS.length; kind++) {
            for (int part = 0; part < ROOTS[kind].length; part++) {
                double right = ROOTS[kind][part][0] * side / 16;
                double ahead = ROOTS[kind][part][1] / 16;
                if (FootprintGround.covered(pieces, place.x() - forwardZ * right + forwardX * ahead,
                        place.z() + forwardX * right + forwardZ * ahead)) {
                    masks[kind] |= 1 << part;
                }
            }
        }
        return masks;
    }

    /**
     * @param age   0..1
     * @param clock seconds, for what flickers
     * @param mask  see {@link #standing}
     */
    static void build(FootprintKind kind, float age, float clock, int mask, Sink sink) {
        switch (kind) {
            case FLAMES -> flames(age, clock, mask, sink);
            case ICE -> crystals(age, mask, sink);
            case BLOSSOMS -> blossoms(age, mask, sink);
        }
    }

    static float ease(float value, float from, float to) {
        float in = Math.clamp((value - from) / (to - from), 0, 1);
        return in * in * (3 - 2 * in);
    }

    private static float sin(double angle) {
        return (float) Math.sin(angle);
    }

    private static float cos(double angle) {
        return (float) Math.cos(angle);
    }

    private static void corner(int index, float x, float y, float z, float tone, float alpha) {
        POINTS[index * 3] = x;
        POINTS[index * 3 + 1] = y;
        POINTS[index * 3 + 2] = z;
        TONES[index] = tone;
        ALPHAS[index] = alpha;
    }

    private static void flames(float age, float clock, int mask, Sink sink) {
        float up = ease(age, 0, 0.08f) * (1 - ease(age, 0.35f, 0.88f));
        float shown = ease(up, 0, 0.2f);
        for (int k = 0; k < FLAMES.length; k++) {
            float height = FLAMES[k][2] * up * (0.82f + 0.13f * sin(clock * 11 + k * 2.1) + 0.08f * sin(clock * 23 + k * 4.7));
            if ((mask & 1 << k) == 0 || height < 0.06f) {
                continue;
            }
            float swayX = sin(clock * 7 + k * 1.7) * 0.30f * Math.min(height, 1.6f);
            float swayY = cos(clock * 6 + k * 2.9) * 0.30f * Math.min(height, 1.6f);
            float wide = (0.6f + 0.4f * up) * (0.7f + 0.18f * FLAMES[k][2]);
            flame(k, height, wide, swayX, swayY, shown, false, sink);
            flame(k, height * 0.62f, wide, swayX, swayY, shown, true, sink);
        }
        for (int k = 0; k < SPARKS; k++) {
            float way = (age * 1.6f + k * 0.33f) % 1;
            float alpha = up * (1 - way);
            if ((mask & 1 << 2 * k) != 0 && alpha > 0.05f) {
                float x = FLAMES[2 * k][0] + 0.35f * sin(6 * way + k);
                float y = FLAMES[2 * k][1] + 0.35f * cos(5 * way + k);
                spindle(x, y, 0.4f + 2.8f * way, 0.10f * (1 - 0.5f * way), 0.15f, 0.8f, alpha, sink);
            }
        }
    }

    private static void flame(int k, float height, float wide, float swayX, float swayY, float shown, boolean core, Sink sink) {
        float[] rise = core ? CORE_RISE : FLAME_RISE;
        float[] width = core ? CORE_WIDTH : FLAME_WIDTH;
        int sides = core ? CORE_SIDES : FLAME_SIDES;
        for (int row = 0; row < rise.length; row++) {
            float up = rise[row];
            float bend = (float) Math.pow(up, 1.7);
            for (int j = 0; j < sides; j++) {
                float angle = TAU * j / sides;
                corner(row * sides + j, FLAMES[k][0] + swayX * bend + width[row] * wide * cos(angle),
                        FLAMES[k][1] + swayY * bend + width[row] * wide * sin(angle), up * height,
                        core ? 0.98f - 0.35f * up : 0.62f - 0.55f * up, (core ? 0.95f - 0.5f * up : 0.72f - 0.5f * up) * shown);
            }
        }
        sink.lattice(rise.length, sides, true, POINTS, TONES, ALPHAS);
    }

    /** A small body with a point at both ends. */
    private static void spindle(float x, float y, float z, float width, float half, float tone, float alpha, Sink sink) {
        for (int row = 0; row < 3; row++) {
            for (int j = 0; j < 4; j++) {
                float around = row == 1 ? width : 0;
                corner(row * 4 + j, x + around * cos(TAU * j / 4), y + around * sin(TAU * j / 4), z + half * (row - 1), tone, alpha);
            }
        }
        sink.lattice(3, 4, true, POINTS, TONES, ALPHAS);
    }

    private static void crystals(float age, int mask, Sink sink) {
        float alpha = 0.88f * (1 - ease(age, 0.72f, 0.98f));
        for (int k = 0; k < CRYSTALS.length; k++) {
            float[] root = CRYSTALS[k];
            float grown = ease(age, 0.06f + 0.015f * k, 0.26f + 0.015f * k) * (1 - 0.75f * ease(age, 0.68f, 0.98f));
            if ((mask & 1 << k) == 0 || grown < 0.03f) {
                continue;
            }
            float height = root[4] * grown;
            float width = (0.17f + 0.09f * root[4]) * (0.5f + 0.5f * grown);
            float lean = 0.25f + 0.125f * (k % 3);
            if (root[2] * root[0] > 0) {
                lean = Math.min(lean, Math.max(0, (CRYSTAL_REACH - Math.abs(root[0]) - width)
                        / Math.max(height * Math.abs(root[2]), 1e-3f)));
            }
            for (int row = 0; row < 3; row++) {
                float up = row == 0 ? 0 : row == 1 ? 0.66f : 1;
                float wide = row == 0 ? width : row == 1 ? width * 0.92f : 0.012f;
                for (int j = 0; j < CRYSTAL_SIDES; j++) {
                    float angle = TAU * j / CRYSTAL_SIDES;
                    corner(row * CRYSTAL_SIDES + j, root[0] + root[2] * lean * height * up + wide * cos(angle),
                            root[1] + root[3] * lean * height * up + wide * sin(angle), up * height, 0.25f + 0.75f * up, alpha);
                }
            }
            sink.lattice(3, CRYSTAL_SIDES, true, POINTS, TONES, ALPHAS);
        }
    }

    private static void blossoms(float age, int mask, Sink sink) {
        for (int k = 0; k < BLOSSOMS.length; k++) {
            float[] root = BLOSSOMS[k];
            float start = root[3];
            if ((mask & 1 << k) == 0 || age <= start) {
                continue;
            }
            float open = ease(age, start, start + 0.24f);
            float size = root[2] * (0.25f + 0.75f * open);
            for (int j = 0; j < PETALS; j++) {
                // The petals come off one after the other, drift a little and lie down.
                float leave = 0.46f + 0.045f * ((j * 2 + k * 3) % PETALS) + 0.03f * k;
                float alpha = (1 - ease(age, Math.max(leave + 0.10f, 0.58f), Math.min(leave + 0.36f, 0.99f)))
                        * ease(age, start, start + 0.04f);
                if (alpha >= 0.02f) {
                    petal(root, k, j, open, size, Math.clamp((age - leave) / 0.26f, 0, 1), alpha, sink);
                }
            }
            float alpha = 1 - ease(age, 0.66f, 0.9f);
            if (alpha > 0.02f) {
                middle(root, size, alpha, sink);
            }
        }
    }

    private static void petal(float[] root, int k, int j, float open, float size, float away, float alpha, Sink sink) {
        float lift = (float) Math.toRadians(82 - 66 * open) * (1 - away) + 0.06f * away;
        float outwards = TAU * j / PETALS + k * 0.7f;
        float turn = outwards + away * 0.9f;
        float x = root[0] + cos(outwards) * away;
        float y = root[1] + sin(outwards) * away;
        float z = 0.12f + 0.004f * j + 0.45f * sin(Math.PI * away) - 0.05f * away;
        for (int row = 0; row < PETAL_ALONG.length; row++) {
            for (int line = 0; line < PETAL_LINES; line++) {
                float across = line - 1;
                float share = PETAL_ALONG[row];
                boolean tip = row == PETAL_ALONG.length - 1;
                float along = (share - (tip && line == 1 ? 0.10f : 0)) * size;
                float side = across * PETAL_WIDTH[row] * size;
                float top = (0.22f * across * across * PETAL_WIDTH[row] + 0.12f * share * share) * size * (1 - 0.6f * away);
                float far = along * cos(lift) - top * sin(lift);
                corner(row * PETAL_LINES + line, x + far * cos(turn) - side * sin(turn), y + far * sin(turn) + side * cos(turn),
                        z + along * sin(lift) + top * cos(lift), 0.22f + 0.62f * share + 0.06f * (j % 2), alpha);
            }
        }
        sink.lattice(PETAL_ALONG.length, PETAL_LINES, false, POINTS, TONES, ALPHAS);
    }

    private static void middle(float[] root, float size, float alpha, Sink sink) {
        float wide = 0.24f * size;
        for (int row = 0; row < 3; row++) {
            float around = row == 0 ? wide : row == 1 ? wide * 0.75f : 0.01f;
            float z = 0.10f + (row == 0 ? 0 : row == 1 ? wide * 0.7f : wide);
            for (int j = 0; j < MIDDLE_SIDES; j++) {
                corner(row * MIDDLE_SIDES + j, root[0] + around * cos(TAU * j / MIDDLE_SIDES),
                        root[1] + around * sin(TAU * j / MIDDLE_SIDES), z, YELLOW, alpha);
            }
        }
        sink.lattice(3, MIDDLE_SIDES, true, POINTS, TONES, ALPHAS);
    }
}
