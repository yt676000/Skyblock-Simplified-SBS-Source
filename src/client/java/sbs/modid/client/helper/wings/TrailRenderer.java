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
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.client.core.perf.Perf;

/**
 * Draws a {@link LightTrail} as soft strips that always turn their broad side to the viewer. A flat strip would vanish in
 * third person, where the camera looks along it. Every strip is four lanes wide: clear at both edges, coloured between, and
 * nearly white in the middle, so it shows in front of a bright sky as well as at night.
 */
final class TrailRenderer {

    private static final int LANES = 4;
    private static final int WHITE = 0xFFFFFF;
    /** Of the five lines between the lanes: place across the strip, alpha, and how far the colour is from white. */
    private static final float[] ACROSS = {-1, -0.4f, 0, 0.4f, 1};
    private static final float[] ALPHA = {0, 0.6f, 0.95f, 0.6f, 0};
    private static final float[] SATURATION = {1, 1, 0.35f, 1, 1};
    /** Blocks along the trail for once through the colours. */
    private static final float BLOCKS_PER_LOOP = 9;
    /** Share of its life a point keeps its full light. */
    private static final float FULL_LIGHT = 0.3f;
    /** At the end the strips are this much narrower. */
    private static final float NARROWER = 0.55f;
    /** The light comes up over so many blocks behind the wearer, so that it does not start inside the body. */
    private static final float RISE = 0.7f;
    /** Nearer to the camera than this there is no light, and the full one only so much further away. */
    private static final float NEAR = 0.6f;
    private static final float NEAR_FADE = 1.8f;
    private static final float PIXEL = 1 / 16f;

    // Scratch objects, render thread only.
    private static final Vector3f HERE = new Vector3f();
    private static final Vector3f BEFORE = new Vector3f();
    private static final Vector3f AFTER = new Vector3f();
    private static final Vector3f WAY = new Vector3f();
    private static final Vector3f WIDE = new Vector3f();
    private static final Vector3f UP = new Vector3f();
    /** Line by line x, y, z of the last and of the current point. */
    private static float[] lastLines = new float[(LANES + 1) * 3];
    private static float[] lines = new float[(LANES + 1) * 3];
    private static int[] lastColors = new int[LANES + 1];
    private static int[] lineColors = new int[LANES + 1];

    private TrailRenderer() {
    }

    /** What a frame needs besides the points; {@code colors} are the palette's, {@code chroma} how far they have run. */
    record Look(TrailSettings settings, int[] colors, int colorCount, float chroma, double now, int alpha) {}

    /**
     * @param toPose from the trail's axes, less the given origin, to the space of the vertices
     * @param flat   the viewer is infinitely far away, as in a menu; else it is the origin of the vertices' space
     */
    static void draw(LightTrail trail, Look look, double originX, double originY, double originZ, Matrix4f toPose,
                     PoseStack.Pose pose, boolean flat, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.trail")) {
            lay(trail, look, originX, originY, originZ, toPose, pose, flat, out);
        }
    }

    /** The same without being measured. */
    static void lay(LightTrail trail, Look look, double originX, double originY, double originZ, Matrix4f toPose,
                    PoseStack.Pose pose, boolean flat, VertexConsumer out) {
        if (trail.count() < 2) {
            return;
        }
        UP.set(0, 1, 0).mul(pose.normal()).normalize();
        TrailKind kind = look.settings.kind();
        float scale = toPose.getScale(WAY).x;
        double end = trail.along(trail.count() - 1);
        for (int strand = 0; strand < kind.strands; strand++) {
            WIDE.set(0, 0, 0);
            for (int i = 0; i < trail.count(); i++) {
                boolean starts = trail.starts(i);
                boolean ends = i == trail.count() - 1 || trail.starts(i + 1);
                place(trail, look.settings, kind, strand, i, originX, originY, originZ, toPose, HERE);
                if (starts && ends) {
                    continue;
                }
                place(trail, look.settings, kind, strand, starts ? i : i - 1, originX, originY, originZ, toPose, BEFORE);
                place(trail, look.settings, kind, strand, ends ? i : i + 1, originX, originY, originZ, toPose, AFTER);
                across(flat);
                line(trail, look, kind, i, end, scale, flat);
                if (!starts) {
                    strip(flat, out);
                }
                float[] swapped = lastLines;
                lastLines = lines;
                lines = swapped;
                int[] colors = lastColors;
                lastColors = lineColors;
                lineColors = colors;
            }
        }
    }

    private static void place(LightTrail trail, TrailSettings settings, TrailKind kind, int strand, int i, double originX,
                              double originY, double originZ, Matrix4f toPose, Vector3f to) {
        float spread = settings.spreadPercent / 100f;
        double along = trail.along(i);
        float side = kind.side(strand, along) * spread;
        float up = kind.height + settings.height() * PIXEL + kind.up(strand, along) * spread;
        toPose.transformPosition((float) (trail.x(i) - originX) + trail.sideX(i) * side, (float) (trail.y(i) - originY) + up,
                (float) (trail.z(i) - originZ) + trail.sideZ(i) * side, to);
    }

    /** Sets {@link #WIDE} square to the way and to the view; it stays as it was where the viewer looks along the way. */
    private static void across(boolean flat) {
        AFTER.sub(BEFORE, WAY);
        if (flat) {
            WAY.cross(0, 0, 1);
        } else {
            WAY.cross(-HERE.x, -HERE.y, -HERE.z);
        }
        if (WAY.lengthSquared() > 1e-8f) {
            WIDE.set(WAY.normalize());
        }
    }

    private static void line(LightTrail trail, Look look, TrailKind kind, int i, double end, float scale, boolean flat) {
        float share = Math.clamp(trail.age(i, look.now) / look.settings.seconds(), 0, 1);
        float light = light(share) * smooth((float) (end - trail.along(i)) / RISE) * look.settings.brightnessPercent / 100f;
        if (!flat) {
            light *= smooth((HERE.length() - NEAR) / NEAR_FADE);
        }
        float half = kind.halfWidth * look.settings.widthPercent / 100f * (1 - NARROWER * share) * scale;
        // Minus: the colours run from the wearer to the end.
        float hue = (float) (trail.along(i) / BLOCKS_PER_LOOP % 1) + look.chroma;
        for (int k = 0; k <= LANES; k++) {
            lines[k * 3] = HERE.x + WIDE.x * half * ACROSS[k];
            lines[k * 3 + 1] = HERE.y + WIDE.y * half * ACROSS[k];
            lines[k * 3 + 2] = HERE.z + WIDE.z * half * ACROSS[k];
            int rgb = WingPalette.sample(look.colors, look.colorCount, hue, SATURATION[k], 1) & WHITE;
            lineColors[k] = rgb | Math.clamp(Math.round(ALPHA[k] * light * look.alpha), 0, 255) << 24;
        }
    }

    /** How much of the light is left after {@code share} of its life, 1 to 0. */
    static float light(float share) {
        return 1 - smooth((share - FULL_LIGHT) / (1 - FULL_LIGHT));
    }

    private static float smooth(float t) {
        float in = Math.clamp(t, 0, 1);
        return in * in * (3 - 2 * in);
    }

    /** @param flat a menu's picture is mirrored in depth, so there the corners go in backwards to face out */
    private static void strip(boolean flat, VertexConsumer out) {
        for (int k = 0; k < LANES; k++) {
            if ((lastColors[k] | lastColors[k + 1] | lineColors[k] | lineColors[k + 1]) >>> 24 == 0) {
                continue;
            }
            int near = flat ? k + 1 : k;
            int far = flat ? k : k + 1;
            vertex(lastLines, lastColors, near, out);
            vertex(lastLines, lastColors, far, out);
            vertex(lines, lineColors, far, out);
            vertex(lines, lineColors, near, out);
        }
    }

    private static void vertex(float[] from, int[] colors, int k, VertexConsumer out) {
        out.addVertex(from[k * 3], from[k * 3 + 1], from[k * 3 + 2], colors[k], 0.5f, 0.5f, OverlayTexture.NO_OVERLAY,
                LightCoordsUtil.FULL_BRIGHT, UP.x, UP.y, UP.z);
    }
}
