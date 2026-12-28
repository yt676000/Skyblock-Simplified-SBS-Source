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
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.client.core.perf.Perf;

/**
 * Draws the dragon wings into a cutout buffer that shows and lights both sides of a face. Unlike the other pairs they are lit by the
 * world with the normals of their faces: without them the folds of the skin could not be seen.
 */
final class DragonRenderer {

    /** Of the four fields of a tint texture; the same numbers as in make_wings.py. */
    private static final float[] SATURATION = {0.95f, 0.7f, 0.4f, 0.12f};
    private static final int HUES = 128;
    /** Share of the colour loop between the back and a point this many pixels away from it. */
    private static final float HUE_PER_PIXEL = 0.35f / 32;

    /** Alpha of the shine where a corner mirrors the light fully. */
    private static final float SHINE_STRENGTH = 0.65f;
    /** How far the skin counts as curved from bone to bone where light is mirrored in it; 0 is flat. */
    private static final float CUSHION = 2.5f;
    /** Alpha below which a corner's shine is not worth a quad. */
    private static final int SHINE_VISIBLE = 5;
    private static final Vector3f SHOULDER = new Vector3f(DragonPose.ROOT_X, DragonPose.ROOT_Y, DragonPose.ROOT_Z);
    /** Degrees the wing folds back while it is slanted, and its share of the slant, see {@link WingStroke#wing}. */
    private static final float SLANT_BACK = 30;
    private static final float SLANT = 0.75f;
    /** Where the skin ends inside the wearer's body, whose back is at -2 and whose lower end at 12. */
    private static final float IN_BODY_Y = -0.4f;
    private static final float IN_BODY_LOW = 12.8f;
    /** Pixels the shine lies above the skin. */
    private static final float SHINE_LIFT = 0.03f;
    /** A model pixel is 1/16 block in the world and larger than this in every menu. */
    private static final float MENU_PIXEL = 0.3f;

    // Scratch objects, render thread only.
    private static final DragonPose POSE = new DragonPose();
    private static final int[][] TINTS = new int[SATURATION.length][HUES];
    private static final Matrix4f BASE = new Matrix4f();
    private static final Matrix4f TURN = new Matrix4f();
    private static final Matrix3f BASE_NORMAL = new Matrix3f();
    private static final Vector3f POINT = new Vector3f();
    private static final Vector3f NORMAL = new Vector3f();
    private static final float[] SKIN = new float[DragonPose.MAX_POINTS * 3];
    private static final float[] SKIN_NORMALS = new float[DragonPose.MAX_POINTS * 3];
    private static final float[] PLACED = new float[DragonPose.MAX_POINTS * 3];
    private static final float[] PLACED_NORMALS = new float[DragonPose.MAX_POINTS * 3];
    private static final int[] SHINE = new int[DragonPose.MAX_POINTS];
    /** 1 where the viewer sees the front of the skin, -1 at its back, which the game lights the other way round. */
    private static final float[] FACING = new float[DragonPose.MAX_POINTS];
    private static final Vector3f LIGHT = new Vector3f();
    private static final Vector3f VIEW = new Vector3f();
    private static final Vector3f HALF = new Vector3f();
    private static final Vector3f ACROSS = new Vector3f();
    private static float[] hard = new float[0];

    private DragonRenderer() {
    }

    /** @param alpha 0..255, below 255 only while Own Player Transparency fades the wearer */
    static void draw(WingRig rig, int light, int alpha, PoseStack.Pose pose, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.wings")) {
            DragonWings wings = DragonWings.get();
            WingRenderer.mounted(WingRenderer.wearerSpace(BASE, pose), rig.style, rig.back, rig.size, rig.settings);
            WingRenderer.wearerNormals(BASE_NORMAL, pose);
            boolean tinted = !rig.settings.originalColors;
            if (tinted) {
                mixTints(rig);
            }
            pose(POSE, rig.back, rig.size, rig.animator, rig.settings);
            for (int i = 0; i < wings.skins.size(); i++) {
                skin(POSE, i, SKIN);
                skin(wings.skins.get(i), DragonPose.STRIPS[i].columns(), tinted, light, alpha, out);
            }
            if (hard.length < wings.largest * 12) {
                hard = new float[wings.largest * 12];
            }
            for (int i = 0; i < wings.parts.size(); i++) {
                DragonWings.Part part = wings.parts.get(i);
                if (part.bone() == DragonPose.Line.BACK) {
                    continue;   // the ridge looked like a bone in the wrong place; the skin runs into the back instead
                }
                hard(POSE, part, hard);
                part(part, tinted, light, alpha, out);
            }
        }
    }

    /** Puts the wing where it is in this frame: {@link #skin} and {@link #hard} read it from there. */
    static void pose(DragonPose pose, float back, float size, WingAnimator animator, WingSettings settings) {
        float behind = back - WingRenderer.BARE_BACK + settings.distance();
        pose.anchor((IN_BODY_Y - WingRenderer.PIVOT_Y + behind) / size + WingRenderer.PIVOT_Y,
                (IN_BODY_LOW - WingRenderer.PIVOT_Z - settings.height()) / size + WingRenderer.PIVOT_Z);
        pose.set(animator, settings);
        animator.stroke.wing(TURN, SHOULDER, SLANT_BACK, SLANT, 0);
    }

    /** {@link DragonPose#skin} with the stroke. The edge in the back stays there, the skin gives way in between. */
    static void skin(DragonPose pose, int index, float[] out) {
        pose.skin(index, out);
        DragonPose.Strip strip = DragonPose.STRIPS[index];
        int columns = strip.columns() + 1;
        for (int i = 0; i < (DragonPose.ROWS + 1) * columns; i++) {
            float firm = strip.b() == DragonPose.Line.BACK ? i % columns / (float) strip.columns() : 0;
            int at = i * 3;
            TURN.transformPosition(out[at], out[at + 1], out[at + 2], POINT);
            out[at] = POINT.x + (out[at] - POINT.x) * firm;
            out[at + 1] = POINT.y + (out[at + 1] - POINT.y) * firm;
            out[at + 2] = POINT.z + (out[at + 2] - POINT.z) * firm;
        }
    }

    /** {@link DragonPose#hard} with the stroke. */
    static void hard(DragonPose pose, DragonWings.Part part, float[] out) {
        pose.hard(part, out);
        WingStroke.move(TURN, out, part.quads() * 12, POINT);
    }

    /** Every corner needs a colour, so they are mixed once per frame. */
    private static void mixTints(WingRig rig) {
        for (int field = 0; field < SATURATION.length; field++) {
            for (int hue = 0; hue < HUES; hue++) {
                TINTS[field][hue] = WingPalette.sample(rig.colors, rig.colorCount, -hue / (float) HUES - rig.chroma,
                        SATURATION[field], 1) & 0xFFFFFF;
            }
        }
    }

    private static void part(DragonWings.Part part, boolean tinted, int light, int alpha, VertexConsumer out) {
        float[] c = part.corners();
        for (int quad = 0; quad < part.quads(); quad++) {
            int first = quad * 12;
            cross(hard, first, first + 3, first + 6, first + 9);
            float nx = NORMAL.x;
            float ny = NORMAL.y;
            float nz = NORMAL.z;
            for (int side = 1; side >= -1; side -= 2) {
                BASE_NORMAL.transform(NORMAL.set(side * nx, ny, nz));
                for (int field = 0; field < SATURATION.length; field++) {
                    if (tinted ? (part.fields()[quad] >> field & 1) == 0 : field > 0) {
                        continue;
                    }
                    for (int k = 0; k < 4; k++) {
                        int corner = quad * 4 + (side > 0 ? k : 3 - k);   // the mirror image still has to face out
                        int uv = corner * DragonWings.STRIDE + 3;
                        int at = corner * 3;
                        BASE.transformPosition(side * hard[at], hard[at + 1], hard[at + 2], POINT);
                        vertex(hard[at], hard[at + 1], c[uv], c[uv + 1], tinted, field, light, alpha, out);
                    }
                }
            }
        }
    }

    private static void skin(DragonWings.Skin skin, int columns, boolean tinted, int light, int alpha,
                             VertexConsumer out) {
        int row = columns + 1;
        skinNormals(columns);
        float[] uv = skin.uv();
        for (int side = 1; side >= -1; side -= 2) {
            place(side, columns);
            for (int quad = 0; quad < DragonPose.ROWS * columns; quad++) {
                int y = quad / columns;
                int x = quad % columns;
                for (int field = 0; field < SATURATION.length; field++) {
                    if (tinted ? (skin.fields()[quad] >> field & 1) == 0 : field > 0) {
                        continue;
                    }
                    for (int k = 0; k < 4; k++) {
                        int corner = side > 0 ? k : 3 - k;
                        int cx = x + (corner == 1 || corner == 2 ? 1 : 0);
                        int cy = y + (corner >= 2 ? 1 : 0);
                        int at = (cy * row + cx) * 3;
                        POINT.set(PLACED[at], PLACED[at + 1], PLACED[at + 2]);
                        NORMAL.set(PLACED_NORMALS[at], PLACED_NORMALS[at + 1], PLACED_NORMALS[at + 2]);
                        vertex(SKIN[at], SKIN[at + 1], uv[0] + (uv[2] - uv[0]) * cx / columns,
                                uv[1] + (uv[3] - uv[1]) * cy / DragonPose.ROWS, tinted, field, light, alpha, out);
                    }
                }
            }
        }
    }

    /** Fills {@link #SKIN_NORMALS} for the strip in {@link #SKIN}. */
    private static void skinNormals(int columns) {
        int row = columns + 1;
        for (int i = 0; i < (DragonPose.ROWS + 1) * row; i++) {
            int left = i % row == 0 ? i : i - 1;
            int right = i % row == columns ? i : i + 1;
            int above = i < row ? i : i - row;
            int below = i >= DragonPose.ROWS * row ? i : i + row;
            cross(SKIN, left * 3, above * 3, right * 3, below * 3);
            SKIN_NORMALS[i * 3] = NORMAL.x;
            SKIN_NORMALS[i * 3 + 1] = NORMAL.y;
            SKIN_NORMALS[i * 3 + 2] = NORMAL.z;
        }
        // At the joint all corners of the first row are one point, which has no normal of its own.
        for (int i = 0; i < row * 3; i++) {
            if (Math.abs(SKIN_NORMALS[i - i % 3]) + Math.abs(SKIN_NORMALS[i - i % 3 + 1]) + Math.abs(SKIN_NORMALS[i - i % 3 + 2]) < 0.5f) {
                SKIN_NORMALS[i] = SKIN_NORMALS[i + row * 3];
            }
        }
    }

    /** Up to four quads share a corner, so all are moved to the buffer's space before any is drawn. */
    private static void place(int side, int columns) {
        for (int i = 0; i < (DragonPose.ROWS + 1) * (columns + 1) * 3; i += 3) {
            BASE.transformPosition(side * SKIN[i], SKIN[i + 1], SKIN[i + 2], POINT);
            PLACED[i] = POINT.x;
            PLACED[i + 1] = POINT.y;
            PLACED[i + 2] = POINT.z;
            BASE_NORMAL.transform(NORMAL.set(side * SKIN_NORMALS[i], SKIN_NORMALS[i + 1], SKIN_NORMALS[i + 2]));
            PLACED_NORMALS[i] = NORMAL.x;
            PLACED_NORMALS[i + 1] = NORMAL.y;
            PLACED_NORMALS[i + 2] = NORMAL.z;
        }
    }

    /**
     * The light that slides over glossy skin: white over the skin, as strong as each corner mirrors a light behind and
     * above the viewer. The game's own lighting has no highlights, so without this the skin is matte.
     */
    static void drawShine(WingRig rig, int light, int alpha, PoseStack.Pose pose, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.wings")) {
            WingRenderer.mounted(WingRenderer.wearerSpace(BASE, pose), rig.style, rig.back, rig.size, rig.settings);
            WingRenderer.wearerNormals(BASE_NORMAL, pose);
            BASE.transformDirection(LIGHT.set(0, 0, 1));
            float pixel = LIGHT.length();
            LIGHT.div(pixel);
            // In a menu everything is looked at straight on, in the world from the camera, which is the origin.
            boolean menu = pixel > MENU_PIXEL;
            pose(POSE, rig.back, rig.size, rig.animator, rig.settings);
            for (int i = 0; i < DragonPose.STRIPS.length; i++) {
                int columns = DragonPose.STRIPS[i].columns();
                skin(POSE, i, SKIN);
                skinNormals(columns);
                for (int side = 1; side >= -1; side -= 2) {
                    place(side, columns);
                    shine(columns, side, menu, pixel * SHINE_LIFT, light, alpha, out);
                }
            }
        }
    }

    private static void shine(int columns, int side, boolean menu, float lift, int light, int alpha,
                              VertexConsumer out) {
        int row = columns + 1;
        // One direction for the whole strip, from its middle: it is small beside its distance to the camera.
        VIEW.set(0, 0, 1);
        if (!menu) {
            int middle = (DragonPose.ROWS / 2 * row + columns / 2) * 3;
            VIEW.set(-PLACED[middle], -PLACED[middle + 1], -PLACED[middle + 2]).normalize();
        }
        // The light stands behind and above the viewer, so there is a streak from every side.
        HALF.set(VIEW).mul(3).add(LIGHT).normalize();
        for (int i = 0; i < (DragonPose.ROWS + 1) * row; i++) {
            int at = i * 3;
            NORMAL.set(PLACED_NORMALS[at], PLACED_NORMALS[at + 1], PLACED_NORMALS[at + 2]);
            float facing = NORMAL.dot(VIEW) < 0 ? -1 : 1;
            // Tight skin is flat, and a flat mirror lights up all at once or not at all. Treated as a cushion
            // between its bones, each strip gets a streak of light along them.
            int left = (i % row == 0 ? i : i - 1) * 3;
            int right = (i % row == columns ? i : i + 1) * 3;
            ACROSS.set(PLACED[right] - PLACED[left], PLACED[right + 1] - PLACED[left + 1], PLACED[right + 2] - PLACED[left + 2]);
            float length = ACROSS.length();
            if (length > 1e-6f) {
                ACROSS.mul(facing * CUSHION * ((i % row) / (float) columns - 0.5f) / length);
            }
            PLACED[at] += NORMAL.x * facing * lift;
            PLACED[at + 1] += NORMAL.y * facing * lift;
            PLACED[at + 2] += NORMAL.z * facing * lift;
            NORMAL.add(ACROSS).normalize();
            float mirrored = Math.max(0, facing * NORMAL.dot(HALF));
            mirrored *= mirrored;
            mirrored *= mirrored;
            mirrored *= mirrored;
            mirrored *= mirrored;   // ^16
            SHINE[i] = Math.round(SHINE_STRENGTH * mirrored * alpha);
            FACING[i] = facing;
        }
        for (int quad = 0; quad < DragonPose.ROWS * columns; quad++) {
            int first = quad / columns * row + quad % columns;
            if (Math.max(Math.max(SHINE[first], SHINE[first + 1]), Math.max(SHINE[first + row], SHINE[first + row + 1]))
                    < SHINE_VISIBLE) {
                continue;
            }
            for (int k = 0; k < 4; k++) {
                int corner = side > 0 ? k : 3 - k;
                int i = first + (corner == 1 || corner == 2 ? 1 : 0) + (corner >= 2 ? row : 0);
                int at = i * 3;
                out.addVertex(PLACED[at], PLACED[at + 1], PLACED[at + 2], SHINE[i] << 24 | 0xFFFFFF, 0.5f, 0.5f,
                        OverlayTexture.NO_OVERLAY, light, LIGHT.x * FACING[i], LIGHT.y * FACING[i], LIGHT.z * FACING[i]);
            }
        }
    }

    /** Uses {@link #POINT} and {@link #NORMAL}, which are already in the buffer's space; x and y are the wearer's. */
    private static void vertex(float x, float y, float u, float v, boolean tinted, int field, int light,
                               int alpha, VertexConsumer out) {
        int rgb = 0xFFFFFF;
        if (tinted) {
            float away = Math.abs(x) + Math.abs(y);   // near enough to the way along the wing, and cheap
            rgb = TINTS[field][(int) (away * HUE_PER_PIXEL * HUES) & HUES - 1];
            u = (u + field % 2) / 2;
            v = (v + field / 2) / 2;
        }
        out.addVertex(POINT.x, POINT.y, POINT.z, rgb | alpha << 24, u, v, OverlayTexture.NO_OVERLAY, light,
                NORMAL.x, NORMAL.y, NORMAL.z);
    }

    /** Puts the normal of the quad a, b, c, d into {@link #NORMAL}; no length if it has no area. */
    private static void cross(float[] p, int a, int b, int c, int d) {
        float ax = p[c] - p[a];
        float ay = p[c + 1] - p[a + 1];
        float az = p[c + 2] - p[a + 2];
        float bx = p[d] - p[b];
        float by = p[d + 1] - p[b + 1];
        float bz = p[d + 2] - p[b + 2];
        NORMAL.set(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx);
        float length = NORMAL.length();
        if (length > 1e-6f) {
            NORMAL.div(length);
        } else {
            NORMAL.zero();
        }
    }
}
