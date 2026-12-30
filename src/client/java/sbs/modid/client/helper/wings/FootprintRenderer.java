/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.client.core.perf.Perf;

/**
 * Draws the prints of a {@link FootprintTrail}: the flat picture on the ground, cut where the ground ends, and what stands on
 * it. The sheet with the pictures is made by scripts/cosmetics/make_footprints.py. Render thread only.
 */
final class FootprintRenderer {

    private static final int COLUMNS = 4;
    private static final int ROWS = 3;
    /** Cells of the sheet. */
    private static final int CHAR = 0;
    private static final int EMBERS = 1;
    private static final int EMBER_CORE = 2;
    private static final int PANE = 3;
    private static final int FROST = 4;
    private static final int FROST_STAGES = 6;
    private static final int PETALS = 10;
    private static final int PETAL_LIGHTS = 11;

    private static final int WHITE = 0xFFFFFF;
    private static final int YELLOW = 0xEEAE46;
    private static final float PIXEL = 1 / 16f;
    /** The pictures lie this far above the ground, and further the further away they are: else the ground shines through. */
    private static final float LIFT = 0.005f;
    private static final float LIFT_PER_BLOCK = 0.0012f;
    /** A palette's colours run once along so many prints. */
    private static final float PRINTS_PER_LOOP = 8;
    private static final float DEEP = 0.78f;
    private static final float PALE = 0.30f;
    /** Ice and petals keep a little light of their own, block light 0..15. */
    private static final int ICE_LIGHT = 6;
    private static final int PETAL_LIGHT = 3;

    /** The render types a kind needs, in the order they are drawn. */
    enum Pass {
        /** The pictures in the light of the place. */
        FLAT_LIT,
        /** The pictures that glow, only of the flames. */
        FLAT_GLOW,
        /** What stands on them. It glows if it is flames. */
        SOLID
    }

    /** What a frame needs besides the prints; {@code colors} are the palette's, {@code chroma} how far they have run. */
    record Look(FootprintSettings settings, int[] colors, int colorCount, float chroma, float clock, float partial, float alpha) {}

    // Scratch objects, render thread only.
    private static final Matrix4f PRINT = new Matrix4f();
    private static final Vector3f POINT = new Vector3f();
    private static final Vector3f NORMAL = new Vector3f();
    private static final Vector3f EDGE = new Vector3f();
    private static final float[] CORNERS = new float[12];
    private static final Lattice LATTICE = new Lattice();
    private static int deep;
    private static int middle;
    private static int bright;

    private FootprintRenderer() {
    }

    static boolean glows(FootprintKind kind) {
        return kind == FootprintKind.FLAMES;
    }

    /**
     * @param toPose from the prints' axes (x, y up, z, blocks), less the given origin, to the space of the vertices
     * @param flat   the viewer is infinitely far away, as in a menu; else it is the origin of the vertices' space
     */
    static void draw(FootprintTrail trail, Pass pass, Look look, double originX, double originY, double originZ, Matrix4f toPose,
                     PoseStack.Pose pose, boolean flat, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.footprints")) {
            lay(trail, pass, look, originX, originY, originZ, toPose, pose, flat, out);
        }
    }

    /** The same without being measured. */
    static void lay(FootprintTrail trail, Pass pass, Look look, double originX, double originY, double originZ, Matrix4f toPose,
                    PoseStack.Pose pose, boolean flat, VertexConsumer out) {
        FootprintKind kind = look.settings.kind();
        List<FootprintTrail.Print> prints = trail.prints();
        for (int i = 0; i < prints.size(); i++) {
            FootprintTrail.Print print = prints.get(i);
            float age = print.age(look.partial);
            float x = (float) (print.place.x() - originX);
            float y = (float) (print.place.y() - originY);
            float z = (float) (print.place.z() - originZ);
            float lift = LIFT + (flat ? 0 : LIFT_PER_BLOCK * (float) Math.sqrt(x * x + y * y + z * z));
            colors(kind, look, print.number);
            if (pass == Pass.SOLID) {
                // Columns: the sole's outer side, up, the toes. That the first is mirrored for a left foot turns the faces.
                PRINT.set(toPose).translate(x, y + lift, z).mul(LATTICE.axes.set(
                        -print.forwardZ * print.side * PIXEL, 0, print.forwardX * print.side * PIXEL, 0,
                        print.forwardX * PIXEL, 0, print.forwardZ * PIXEL, 0,
                        0, PIXEL, 0, 0,
                        0, 0, 0, 1));
                LATTICE.start(look.alpha, print.side < 0, !glows(kind),
                        glows(kind) ? LightCoordsUtil.FULL_BRIGHT : light(print.light, kind), pose, out);
                FootprintShapes.build(kind, age, look.clock + print.number * 1.37f, print.standing[kind.ordinal()], LATTICE);
                continue;
            }
            PRINT.set(toPose).translate(x, y, z);
            NORMAL.set(0, 1, 0).mulDirection(PRINT).normalize();
            picture(kind, pass, print, age, look.alpha, lift, out);
        }
    }

    private static int light(int light, FootprintKind kind) {
        return LightCoordsUtil.lightCoordsWithEmission(light, kind == FootprintKind.ICE ? ICE_LIGHT : PETAL_LIGHT);
    }

    private static void colors(FootprintKind kind, Look look, int number) {
        if (look.settings.originalColors) {
            deep = kind.deep;
            middle = kind.middle;
            bright = kind.bright;
            return;
        }
        float place = look.chroma + number / PRINTS_PER_LOOP;
        deep = WingPalette.sample(look.colors, look.colorCount, place, 1, DEEP) & WHITE;
        middle = WingPalette.sample(look.colors, look.colorCount, place, 1, 1) & WHITE;
        bright = WingPalette.sample(look.colors, look.colorCount, place, PALE, 1) & WHITE;
    }

    private static int tone(float tone) {
        if (tone >= FootprintShapes.YELLOW) {
            return YELLOW;
        }
        return tone < 0.5f ? mix(deep, middle, tone * 2) : mix(middle, bright, Math.min(1, tone * 2 - 1));
    }

    private static int mix(int from, int to, float share) {
        int rgb = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            rgb = rgb << 8 | Math.round((from >> shift & 0xFF) * (1 - share) + (to >> shift & 0xFF) * share);
        }
        return rgb;
    }

    private static void picture(FootprintKind kind, Pass pass, FootprintTrail.Print print, float age, float alpha, float lift,
                                VertexConsumer out) {
        float left = alpha * (1 - FootprintShapes.ease(age, 0.55f, 0.95f));
        switch (kind) {
            case FLAMES -> {
                if (pass == Pass.FLAT_LIT) {
                    cell(CHAR, print, WHITE, left, print.light, lift, out);
                } else {
                    float heat = left * (1 - FootprintShapes.ease(age, 0.25f, 0.85f));
                    cell(EMBERS, print, middle, heat, LightCoordsUtil.FULL_BRIGHT, lift * 1.6f, out);
                    cell(EMBER_CORE, print, bright, heat, LightCoordsUtil.FULL_BRIGHT, lift * 2.2f, out);
                }
            }
            case ICE -> {
                float shown = left * FootprintShapes.ease(age, -0.02f, 0.05f);
                int stage = Math.min(FROST_STAGES - 1, (int) (FootprintShapes.ease(age, 0, 0.30f) * FROST_STAGES));
                cell(PANE, print, middle, shown, light(print.light, kind), lift, out);
                cell(FROST + stage, print, bright, shown, light(print.light, kind), lift * 1.6f, out);
            }
            case BLOSSOMS -> {
                float shown = left * FootprintShapes.ease(age, 0, 0.08f);
                cell(PETALS, print, middle, shown, light(print.light, kind), lift, out);
                cell(PETAL_LIGHTS, print, bright, shown, light(print.light, kind), lift * 1.6f, out);
            }
        }
    }

    /** One picture of the sheet on every piece of the ground under the print. {@link #PRINT} and {@link #NORMAL} are set. */
    private static void cell(int cell, FootprintTrail.Print print, int rgb, float alpha, int light, float lift,
                             VertexConsumer out) {
        int argb = rgb | Math.clamp(Math.round(alpha * 255), 0, 255) << 24;
        if (argb >>> 24 == 0) {
            return;
        }
        List<double[]> pieces = print.place.pieces();
        for (int i = 0; i < pieces.size(); i++) {
            double[] piece = pieces.get(i);
            int corners = piece.length / 2;
            // A fan of four-cornered faces; an odd one ends in a face with two corners in one place.
            for (int first = 1; first < corners - 1; first += 2) {
                int last = Math.min(first + 2, corners - 1);
                corner(cell, print, piece, 0, argb, light, lift, out);
                corner(cell, print, piece, first, argb, light, lift, out);
                corner(cell, print, piece, first + 1, argb, light, lift, out);
                corner(cell, print, piece, last, argb, light, lift, out);
            }
        }
    }

    private static void corner(int cell, FootprintTrail.Print print, double[] piece, int index, int argb, int light, float lift,
                               VertexConsumer out) {
        float x = (float) (piece[index * 2] - print.place.x());
        float z = (float) (piece[index * 2 + 1] - print.place.z());
        float right = (-x * print.forwardZ + z * print.forwardX) * print.side;
        float ahead = x * print.forwardX + z * print.forwardZ;
        float u = Math.clamp(0.5f + right / (float) (2 * FootprintGround.HALF_WIDTH), 0.002f, 0.998f);
        float v = Math.clamp(0.5f - ahead / (float) (2 * FootprintGround.HALF_LENGTH), 0.002f, 0.998f);
        PRINT.transformPosition(x, lift, z, POINT);
        out.addVertex(POINT.x, POINT.y, POINT.z, argb, (cell % COLUMNS + u) / COLUMNS, (cell / COLUMNS + v) / ROWS,
                OverlayTexture.NO_OVERLAY, light, NORMAL.x, NORMAL.y, NORMAL.z);
    }

    /** Turns the shapes' corners into faces. {@link #PRINT} leads from their axes to the vertices. */
    private static final class Lattice implements FootprintShapes.Sink {
        private final Matrix4f axes = new Matrix4f();
        private final Vector3f up = new Vector3f();
        private VertexConsumer out;
        private float alpha;
        private boolean backwards;
        private boolean lit;
        private int light;

        private void start(float alpha, boolean backwards, boolean lit, int light, PoseStack.Pose pose, VertexConsumer out) {
            this.alpha = alpha;
            this.backwards = backwards;
            this.lit = lit;
            this.light = light;
            this.out = out;
            up.set(0, 0, 1).mulDirection(PRINT).normalize();
        }

        @Override
        public void lattice(int rows, int columns, boolean closed, float[] points, float[] tones, float[] alphas) {
            for (int row = 0; row < rows - 1; row++) {
                for (int column = 0; column < (closed ? columns : columns - 1); column++) {
                    int here = row * columns + column;
                    int beside = row * columns + (column + 1) % columns;
                    int second = backwards ? here + columns : beside;
                    int fourth = backwards ? beside : here + columns;
                    place(points, here, 0);
                    place(points, second, 3);
                    place(points, beside + columns, 6);
                    place(points, fourth, 9);
                    NORMAL.set(up);
                    if (lit) {
                        face(closed);
                    }
                    emit(0, here, tones, alphas);
                    emit(3, second, tones, alphas);
                    emit(6, beside + columns, tones, alphas);
                    emit(9, fourth, tones, alphas);
                }
            }
        }

        private static void place(float[] points, int corner, int to) {
            PRINT.transformPosition(points[corner * 3], points[corner * 3 + 1], points[corner * 3 + 2], POINT);
            CORNERS[to] = POINT.x;
            CORNERS[to + 1] = POINT.y;
            CORNERS[to + 2] = POINT.z;
        }

        /** Square to the face, from its two diagonals. A petal is seen from both sides and lit as from above. */
        private void face(boolean closed) {
            NORMAL.set(CORNERS[6] - CORNERS[0], CORNERS[7] - CORNERS[1], CORNERS[8] - CORNERS[2]);
            EDGE.set(CORNERS[9] - CORNERS[3], CORNERS[10] - CORNERS[4], CORNERS[11] - CORNERS[5]);
            NORMAL.cross(EDGE);
            if (NORMAL.lengthSquared() < 1e-16f) {
                NORMAL.set(up);
                return;
            }
            NORMAL.normalize();
            if (!closed && NORMAL.dot(up) < 0) {
                NORMAL.negate();
            }
        }

        private void emit(int from, int corner, float[] tones, float[] alphas) {
            int argb = tone(tones[corner]) | Math.clamp(Math.round(alphas[corner] * alpha * 255), 0, 255) << 24;
            out.addVertex(CORNERS[from], CORNERS[from + 1], CORNERS[from + 2], argb, 0.5f, 0.5f, OverlayTexture.NO_OVERLAY, light,
                    NORMAL.x, NORMAL.y, NORMAL.z);
        }
    }
}
