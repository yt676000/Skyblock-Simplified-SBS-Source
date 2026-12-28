/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Geometry of the RGB Cyber Wings, built once and shared by every wearer.
 *
 * <p>Units are model pixels (1/16 block). A blade lies in its own space: x runs outward along the
 * blade, y towards the wearer's front, z up. {@link WingAnimator} places it on the back.
 */
public final class WingMesh {
    public enum Material { SILVER, DARK, GLOW, RIM, PLATE, CORE }

    /**
     * Four corners as xyz triples, counter-clockwise seen from outside, and the outward unit normal.
     * Hue, saturation and brightness only matter for the lit materials. The arrays are shared: read only.
     */
    public record Quad(Material material, float[] corners, float[] normal, float hue, float saturation,
                       float brightness) {}

    public static final int BLADES_PER_SIDE = 4;
    private static final float[] LENGTHS = {27, 28, 27, 25};
    private static final float HUE_PER_PIXEL = 0.012f;
    private static final float HUE_PER_BLADE = 0.2f;
    private static final float HUE_START = -0.13f;
    private static final float TEXEL = 0.5f;
    private static final float BLADE_START = 7.5f;

    /** Where the blades are jointed to the pack, sideways from its centre. */
    public static final float ROOT_X = 2.2f;

    // Must stand above BLADES: static fields are set in this order and the builders need it.
    private static final int[][] FACES = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {1, 2, 6, 5}, {2, 3, 7, 6}, {3, 0, 4, 7}};

    /** The metal arm of a blade: its hinges are its corners, the plate sits on the last piece. */
    private static final float[][] ARM = {{0, 0}, {5.5f, -1.3f}, {9.5f, 1.2f}};
    /** Pieces of a blade that are stiff in themselves. */
    static final int LINKS = ARM.length;

    private static final List<List<List<Quad>>> BLADE_LINKS = buildBlades();
    private static final List<List<Quad>> BLADES = joined(BLADE_LINKS);
    private static final List<Quad> CORE = buildCore();
    private static final List<Quad> SPINE = buildSpine();
    /** Front of the pack: here the spine starts. */
    static final float PACK_Y = -6;

    private WingMesh() {}

    /**
     * How far behind the back the blades are jointed. The room in front of them is for the swinging
     * arms and the cape. Every other blade sits a little further back, so they do not cut into each other.
     */
    public static float rootY(int blade) {
        return -7.6f - 0.35f * (blade % 2);
    }

    public static float rootZ(int blade) {
        return 21.2f - 1.9f * blade;
    }

    /** Quads of blade {@code index}, 0 = top. Both sides share them; the left side is mirrored. */
    public static List<Quad> blade(int index) {
        return BLADES.get(index);
    }

    /** One stiff piece of a blade, 0 = at the pack; in the blade's space. It turns around {@link #hinge}. */
    static List<Quad> link(int blade, int link) {
        return BLADE_LINKS.get(blade).get(link);
    }

    /** Along the blade (0) or up (1): where a piece is hinged to the one before it. */
    static float hinge(int link, int axis) {
        return ARM[link][axis];
    }

    /** Backpack plate and pixel core, in wearer space: x sideways, y to the front, z up from the feet. */
    public static List<Quad> core() {
        return CORE;
    }

    static List<Quad> spine() {
        return SPINE;
    }

    private static List<List<List<Quad>>> buildBlades() {
        List<List<List<Quad>>> blades = new ArrayList<>();
        for (int i = 0; i < BLADES_PER_SIDE; i++) {
            List<List<Quad>> links = new ArrayList<>();
            for (int k = 0; k < LINKS; k++) {
                links.add(new ArrayList<>());
            }
            buildArm(links, LENGTHS[i], HUE_START + i * HUE_PER_BLADE);
            buildPlate(links.getLast(), LENGTHS[i], HUE_START + i * HUE_PER_BLADE);
            blades.add(links.stream().map(List::copyOf).toList());
        }
        return List.copyOf(blades);
    }

    private static List<List<Quad>> joined(List<List<List<Quad>>> blades) {
        return blades.stream().map(links -> links.stream().flatMap(List::stream).toList()).toList();
    }

    private static void buildArm(List<List<Quad>> links, float length, float hue) {
        float[][] path = {ARM[0], ARM[1], ARM[2], {length - 7, 1.2f}};
        for (int k = 0; k < path.length - 1; k++) {
            float[] a = path[k];
            float[] b = path[k + 1];
            List<Quad> out = links.get(k);
            segment(out, Material.SILVER, a, b, 0.12f, 0.62f, -0.62f, 0.42f, 0.12f, 0);
            segment(out, Material.DARK, a, b, -0.55f, 0.12f, -0.5f, 0.36f, 0.1f, 0);
            int steps = 4;
            for (int s = 0; s < steps; s++) {
                float[] from = lerp(a, b, s / (float) steps);
                float[] to = lerp(a, b, (s + 1) / (float) steps);
                segment(out, Material.GLOW, from, to, -0.3f, -0.08f, -0.6f, -0.45f, 0, hue + from[0] * HUE_PER_PIXEL);
            }
        }
        for (int k = 1; k <= 2; k++) {
            float[] joint = path[k];
            float jointHue = hue + joint[0] * HUE_PER_PIXEL;
            List<Quad> out = links.get(k - 1);
            diamond(out, Material.DARK, joint, 0.85f, -0.8f, 0.6f, 0);
            diamond(out, Material.SILVER, joint, 0.6f, -0.92f, -0.8f, 0);
            diamond(out, Material.GLOW, joint, 0.3f, -1.0f, -0.9f, jointHue);
        }
        segment(links.getLast(), Material.SILVER, new float[] {length - 7, 1.2f}, new float[] {length - 5.6f, 1.2f}, -0.2f, 0.45f, -0.45f, 0.25f, 0, 0);
    }

    private static void buildPlate(List<Quad> out, float length, float hue) {
        int columns = (int) ((length - BLADE_START) / TEXEL);
        int[] tops = new int[columns];
        Set<Long> filled = new HashSet<>();
        for (int c = 0; c < columns; c++) {
            float x = c * TEXEL + BLADE_START;
            float t = c / (float) (columns - 1);
            float rise = x < length - 6.5f ? 0 : (x - (length - 6.5f)) * 0.12f;
            tops[c] = Math.round(rise / TEXEL);
            double width = 4.2 * Math.min(1, Math.pow(t / 0.22, 0.8));
            if (t >= 0.5) width *= Math.max(0, 1 - Math.pow((t - 0.5) / 0.5, 1.5));
            if (t < 0.85) width += 0.5 * (c % 6) / 6.0;
            int rows = Math.max(1, (int) Math.round(width / TEXEL));
            for (int r = 0; r < rows; r++) filled.add(key(c, r - tops[c]));
        }
        for (long cell : filled) {
            int c = (int) (cell >> 32);
            int down = (int) cell;
            int r = down + tops[c];
            boolean left = filled.contains(key(c - 1, down));
            boolean right = filled.contains(key(c + 1, down));
            boolean below = filled.contains(key(c, down + 1));
            boolean above = filled.contains(key(c, down - 1));
            boolean rim = !below || !left || !right;
            boolean cut = !rim && r > 0 && (c + r) % 12 == 0;
            boolean line = !rim && (r == 3 || ((r == 4 || r == 5) && (c % 12 == 5 || c % 12 == 6)));

            float x = BLADE_START + c * TEXEL;
            float z = 0.6f - (down + 1) * TEXEL;
            float cellHue = hue + x * HUE_PER_PIXEL + r * 0.006f;
            Material material = cut ? Material.DARK : rim || line ? Material.RIM : Material.PLATE;
            float saturation = rim ? 0.88f : line ? 0.6f : 0.98f;
            // The noise is fixed per cell so the texture does not flicker.
            float noise = Math.floorMod(c * 73 + r * 151, 17) / 16f;
            float brightness = rim || line ? 1 : 0.58f + 0.2f * noise + (r < 2 ? 0.12f : 0);
            float front = rim ? -0.3f : line ? -0.24f : cut ? -0.12f : -0.2f;
            float back = rim ? 0.12f : line ? 0.08f : cut ? 0.02f : 0.05f;
            box(out, material, x, x + TEXEL, front, back, z, z + TEXEL, cellHue, saturation, brightness,
                    !left, !right, !below, !above);
        }
    }

    /** Joins the pack to the back, through the cape if one is worn: one pixel long, from 0 to the front. */
    private static List<Quad> buildSpine() {
        List<Quad> out = new ArrayList<>();
        solid(out, Material.DARK, -1.5f, 1.5f, 0, 1, 15, 21);
        return List.copyOf(out);
    }

    private static List<Quad> buildCore() {
        List<Quad> out = new ArrayList<>();
        solid(out, Material.DARK, -3, 3, -7.1f, -6, 13.4f, 22.6f);
        solid(out, Material.SILVER, -2.4f, 2.4f, -7.5f, -7, 14.4f, 21.8f);
        String[] rows = {".dddd.", "dsccsd", "dcwwcd", "dcwwcd", "dsccsd", ".dddd."};
        for (int r = 0; r < rows.length; r++) {
            for (int c = 0; c < rows[r].length(); c++) {
                float x = c - 3;
                float z = 20.1f - r;
                switch (rows[r].charAt(c)) {
                    case 'd' -> solid(out, Material.DARK, x, x + 1, -8.7f, -7, z, z + 1);
                    case 's' -> solid(out, Material.SILVER, x, x + 1, -8.6f, -7, z, z + 1);
                    // Core cells keep the chosen core colour; saturation 0.5 marks the hot centre.
                    case 'c' -> box(out, Material.CORE, x, x + 1, -8.45f, -7, z, z + 1, 0, 1, 0.9f, true, true, true, true);
                    case 'w' -> box(out, Material.CORE, x, x + 1, -8.6f, -7, z, z + 1, 0, 0.5f, 1, true, true, true, true);
                    default -> { }
                }
            }
        }
        return List.copyOf(out);
    }

    private static void solid(List<Quad> out, Material m, float x0, float x1, float y0, float y1, float z0, float z1) {
        box(out, m, x0, x1, y0, y1, z0, z1, 0, 0, 1, true, true, true, true);
    }

    private static void box(List<Quad> out, Material m, float x0, float x1, float y0, float y1, float z0, float z1,
            float hue, float saturation, float brightness, boolean left, boolean right, boolean bottom, boolean top) {
        float[][] v = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
        boolean[] visible = {bottom, top, true, right, true, left};
        faces(out, m, v, hue, saturation, brightness, visible);
    }

    /** Box from a to b in the x/z plane; w0..w1 is its extent across the path. */
    private static void segment(List<Quad> out, Material m, float[] a, float[] b, float w0, float w1, float y0, float y1, float extend, float hue) {
        float dx = b[0] - a[0];
        float dz = b[1] - a[1];
        float length = (float) Math.hypot(dx, dz);
        oriented(out, m, a, dx / length, dz / length, -extend, length + extend, w0, w1, y0, y1, hue);
    }

    private static void diamond(List<Quad> out, Material m, float[] at, float half, float y0, float y1, float hue) {
        float d = (float) Math.sqrt(0.5);
        oriented(out, m, at, d, d, -half, half, -half, half, y0, y1, hue);
    }

    private static void oriented(List<Quad> out, Material m, float[] o, float ux, float uz, float l0, float l1, float w0, float w1, float y0, float y1, float hue) {
        float[][] local = {{l0, y0, w0}, {l1, y0, w0}, {l1, y1, w0}, {l0, y1, w0}, {l0, y0, w1}, {l1, y0, w1}, {l1, y1, w1}, {l0, y1, w1}};
        float[][] v = new float[8][];
        for (int i = 0; i < 8; i++) {
            float l = local[i][0];
            float w = local[i][2];
            v[i] = new float[] {o[0] + l * ux - w * uz, local[i][1], o[1] + l * uz + w * ux};
        }
        faces(out, m, v, hue, 0.95f, 1, new boolean[] {true, true, true, true, true, true});
    }

    private static void faces(List<Quad> out, Material m, float[][] v, float hue, float saturation, float brightness, boolean[] visible) {
        for (int f = 0; f < 6; f++) {
            if (!visible[f]) continue;
            float[] corners = new float[12];
            for (int i = 0; i < 4; i++) System.arraycopy(v[FACES[f][i]], 0, corners, i * 3, 3);
            out.add(new Quad(m, corners, normal(corners), hue, saturation, brightness));
        }
    }

    private static float[] normal(float[] c) {
        float ax = c[3] - c[0];
        float ay = c[4] - c[1];
        float az = c[5] - c[2];
        float bx = c[6] - c[3];
        float by = c[7] - c[4];
        float bz = c[8] - c[5];
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        return new float[] {nx / length, ny / length, nz / length};
    }

    private static float[] lerp(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
    }

    private static long key(int column, int row) {
        return ((long) column << 32) | (row & 0xffffffffL);
    }
}
