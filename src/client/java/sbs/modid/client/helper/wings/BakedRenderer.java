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
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.perf.Perf;
import sbs.modid.client.helper.wings.BakedModel.Layer;
import sbs.modid.client.helper.wings.BakedModel.Pulse;

/**
 * Draws a {@link WornPiece}. The pose handed in is the body part it hangs on, body or head: both have their origin at the
 * neck. Opaque layers shine the way {@link WingRenderer} explains; see-through ones use the type of glowing eyes
 * or {@link WardrobeLight}, which leave the depth alone, so light never hides what is behind it.
 */
final class BakedRenderer {

    private static final Identifier WHITE = SkyblockSimplifiedSBS.id("textures/wings/white.png");
    private static final float TAU = (float) (Math.PI * 2);
    /** A pose this large belongs to a picture in a menu, which has no vanishing point. */
    private static final float MENU_SCALE = 4;

    // Scratch objects, render thread only.
    private static final Matrix4f MATRIX = new Matrix4f();
    private static final Matrix4f BACK = new Matrix4f();
    private static final Matrix3f NORMALS = new Matrix3f();
    private static final Vector3f EYE = new Vector3f();
    private static final Vector3f POINT = new Vector3f();
    private static final Vector3f NORMAL = new Vector3f();
    private static final Vector3f UP = new Vector3f();
    private static final float[] QUAD = new float[12];
    private static float[] placed = new float[0];
    private static float[] smooth = new float[0];
    private static int[] mixed = new int[0];
    /** The view is from infinitely far away, along {@link #EYE}. */
    private static boolean flatView;

    private BakedRenderer() {
    }

    /**
     * @param alpha 0..255, below 255 only while Own Player Transparency fades the wearer or the piece is faded itself
     * @param faded the latter, see {@link WingFade}
     */
    static void submit(WornPiece piece, PoseStack pose, SubmitNodeCollector collector, int light, int alpha, boolean faded) {
        for (Layer layer : piece.rig.model.head.layers) {
            float shown = shown(layer, piece.rig.states);
            if (shown <= 0.004f) {
                continue;
            }
            collector.submitCustomGeometry(pose, faded ? fadedType(layer, piece.recolored) : type(layer, piece.recolored),
                    (at, out) -> draw(piece, layer, shown, light, alpha, faded, at, out));
        }
        if (piece.rig.jet != null && piece.rig.jet.throttle() > 0.05f) {
            collector.submitCustomGeometry(pose, RenderTypes.eyes(WHITE), (at, out) -> jet(piece, alpha, at, out));
        }
    }

    private static void jet(WornPiece piece, int alpha, PoseStack.Pose pose, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.wings")) {
            piece.mounted(WingRenderer.wearerSpace(MATRIX, pose));
            findEye(pose);
            int tint = WingPalette.sample(piece.colors, piece.colorCount, 0.1f - piece.chroma, 1, 1);
            piece.rig.jet.draw(piece.rig.points, MATRIX, EYE, flatView, tint, 0.4f + 0.6f * piece.light, alpha, out);
        }
    }

    private static RenderType type(Layer layer, boolean recolored) {
        if (layer.additive() && layer.texture == null) {
            return WardrobeLight.TYPE;
        }
        var texture = recolored ? layer.tintId : layer.textureId;
        if (layer.clear() || layer.additive()) {
            return layer.glow ? RenderTypes.eyes(texture) : RenderTypes.entityTranslucent(texture);
        }
        if (layer.texture == null && !layer.flat) {
            return RenderTypes.entitySolid(texture);
        }
        return layer.flat && !layer.glow ? RenderTypes.entityCutout(texture) : RenderTypes.entityCutoutCull(texture);
    }

    /** What stands for {@link #type} while the piece is faded: nothing see-through that would claim the depth. */
    private static RenderType fadedType(Layer layer, boolean recolored) {
        if ((layer.clear() || layer.additive()) && (layer.glow || layer.texture == null && layer.additive())) {
            return type(layer, recolored);
        }
        var texture = recolored ? layer.tintId : layer.textureId;
        return layer.flat && !layer.glow ? WingFade.bothSides(texture) : WingFade.culled(texture);
    }

    /** The same into a still picture, in the colours it was designed in and fully lit. */
    static void picture(WornPiece piece, PoseStack.Pose pose, PictureCanvas canvas) {
        for (Layer layer : piece.rig.model.head.layers) {
            float shown = shown(layer, piece.rig.states);
            if (shown > 0.004f) {
                canvas.paint(layer.textureId, pictureKind(layer));
                draw(piece, layer, shown, LightCoordsUtil.FULL_BRIGHT, 255, false, pose, canvas);
            }
        }
    }

    /** What stands for {@link #type} there. */
    private static PictureCanvas.Kind pictureKind(Layer layer) {
        if (layer.additive() && layer.texture == null) {
            return PictureCanvas.Kind.LIGHT;
        }
        if (layer.clear() || layer.additive()) {
            return layer.glow ? PictureCanvas.Kind.GLOW : PictureCanvas.Kind.CLEAR;
        }
        if (layer.texture == null && !layer.flat) {
            return PictureCanvas.Kind.SOLID;
        }
        return layer.flat && !layer.glow ? PictureCanvas.Kind.SHEET : PictureCanvas.Kind.CUTOUT;
    }

    private static float shown(Layer layer, float[] states) {
        if (layer.states == null) {
            return 1;
        }
        float sum = 0;
        for (int i = 0; i < layer.states.length; i++) {
            sum += layer.states[i] * states[i];
        }
        return Math.clamp(sum, 0, 1);
    }

    private static void draw(WornPiece piece, Layer layer, float shown, int light, int alpha, boolean faded,
                             PoseStack.Pose pose, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.wings")) {
            piece.mounted(WingRenderer.wearerSpace(MATRIX, pose));
            WingRenderer.wearerNormals(NORMALS, pose);
            UP.set(0, -1, 0).mul(pose.normal()).normalize();
            boolean toViewer = layer.face != null || layer.rim != null;
            if (toViewer) {
                findEye(pose);
            }
            boolean plain = layer.additive() && layer.texture == null;
            float slide = (float) (piece.rig.time * layer.scroll % 1);
            if (layer.smooth) {
                smoothNormals(piece.rig, layer);
            }
            for (int side = 1; side >= (layer.mirror ? -1 : 1); side -= 2) {
                if (layer.only == -side) {
                    continue;
                }
                mix(piece, layer, side, shown, alpha, faded);
                place(piece.rig, side);
                boolean both = layer.flat && (layer.glow || plain) && layer.face == null;
                for (int quad = 0; quad < layer.quads; quad++) {
                    if (layer.face == null) {
                        surface(piece.rig, layer, quad, side, light, slide, plain, false, out);
                        if (both) {
                            surface(piece.rig, layer, quad, side, light, slide, plain, true, out);
                        }
                    } else {
                        facing(piece.rig, layer, quad, side, slide, plain, out);
                    }
                }
            }
        }
    }

    /** Where the viewer is, in the piece's own space. The camera is the origin of every pose in the world. */
    private static void findEye(PoseStack.Pose pose) {
        MATRIX.invert(BACK);
        flatView = pose.pose().getScale(NORMAL).x > MENU_SCALE;
        if (flatView) {
            BACK.transformDirection(0, 0, 1, EYE).normalize();
        } else {
            BACK.transformPosition(0, 0, 0, EYE);
        }
    }

    private static void place(BakedRig rig, int side) {
        int count = rig.points.length;
        if (placed.length < count) {
            placed = new float[count];
        }
        for (int i = 0; i < count; i += 3) {
            MATRIX.transformPosition(rig.points[i] * side, rig.points[i + 1], rig.points[i + 2], POINT);
            placed[i] = POINT.x;
            placed[i + 1] = POINT.y;
            placed[i + 2] = POINT.z;
        }
    }

    /** Works out this frame's colour of every paint. */
    static int[] mix(WornPiece piece, Layer layer, int side, float shown, int alpha, boolean faded) {
        BakedModel model = piece.rig.model;
        int count = model.head.paints;
        if (mixed.length < count) {
            mixed = new int[count];
        }
        int[] colors = side > 0 ? piece.colors : piece.colorsLeft;
        int colorCount = side > 0 ? piece.colorCount : piece.colorCountLeft;
        boolean shines = layer.glow || layer.additive();
        boolean painted = piece.recolored && layer.tint != null;
        float light = layer.core ? piece.coreLight : piece.light;
        boolean ownColor = layer.core && piece.coreColor >= 0;
        boolean solidLight = layer.glow && !layer.clear() && !layer.additive();
        for (int i = 0; i < count; i++) {
            int at = i * BakedModel.PAINT_VALUES;
            byte[] paint = model.paints;
            float strength = pulse(piece, paint[at + 6] & 0xFF, (paint[at + 7] & 0xFF) / 256f, side)
                    * (shines ? light : 1) * (solidLight ? shown : 1);
            float share = (paint[at + 3] & 0xFF) / 255f * strength;
            float opacity = (paint[at + 5] & 0xFF) / 255f * shown;
            // What only shines gets fainter by losing opacity; everything else gets darker.
            if (layer.clear() && layer.glow) {
                opacity *= strength;
                share = (paint[at + 3] & 0xFF) / 255f;
            }
            int color = 0;
            if (share > 0 || painted) {
                color = ownColor ? piece.coreColor
                        : WingPalette.sample(colors, colorCount, (paint[at + 4] & 0xFF) / 256f - piece.chroma, 1, 1);
            }
            float fixed = shines && !layer.clear() ? strength : 1;
            // Faded, the alpha of a solid layer counts, which nobody looks at otherwise.
            int argb = faded && !layer.clear() && !layer.additive() ? alpha : WingFade.alpha(opacity, alpha);
            for (int channel = 0; channel < 3; channel++) {
                int part = color >> 16 - channel * 8 & 0xFF;
                float value = painted ? part * fixed : (paint[at + channel] & 0xFF) * fixed + part * share;
                argb = argb << 8 | Math.clamp(Math.round(value), 0, 255);
            }
            mixed[i] = argb;
        }
        return mixed;
    }

    private static float pulse(WornPiece piece, int index, float delay, int side) {
        if (index == 0) {
            return 1;
        }
        BakedModel.Header head = piece.rig.model.head;
        Pulse pulse = head.pulses[index];
        if ("level".equals(pulse.clock)) {
            float[] curve = head.levels[side > 0 ? 0 : 1][pulse.channel];
            double at = piece.rig.time / head.levelSeconds % 1 * curve.length;
            int from = (int) at;
            float level = curve[from] + (curve[(from + 1) % curve.length] - curve[from]) * (float) (at - from);
            return pulse.base + pulse.amp * Math.clamp((level - delay) * pulse.sharp, 0, 1);
        }
        if ("puff".equals(pulse.clock)) {
            return piece.rig.engine.solid(pulse.channel);
        }
        double turn = "phase".equals(pulse.clock) ? piece.rig.phase() * pulse.speed : piece.rig.time * pulse.speed % 1;
        float wave = 0.5f + 0.5f * (float) Math.sin(TAU * (turn - delay));
        float peak = wave;
        for (int i = 1; i < pulse.power; i++) {
            peak *= wave;
        }
        return Math.max(0, pulse.base + pulse.amp * peak);
    }

    private static void smoothNormals(BakedRig rig, Layer layer) {
        if (smooth.length < rig.points.length) {
            smooth = new float[rig.points.length];
        }
        for (int i = 0; i < layer.corners.length; i++) {
            int at = layer.corners[i] * 3;
            smooth[at] = 0;
            smooth[at + 1] = 0;
            smooth[at + 2] = 0;
        }
        for (int quad = 0; quad < layer.quads; quad++) {
            faceNormal(rig.points, layer.corners, quad * 4);
            for (int i = quad * 4; i < quad * 4 + 4; i++) {
                int at = layer.corners[i] * 3;
                smooth[at] += NORMAL.x;
                smooth[at + 1] += NORMAL.y;
                smooth[at + 2] += NORMAL.z;
            }
        }
    }

    /** The cross product of the diagonals: also right for a triangle, whose last corner is there twice. */
    private static void faceNormal(float[] points, char[] corners, int at) {
        int a = corners[at] * 3;
        int b = corners[at + 1] * 3;
        int c = corners[at + 2] * 3;
        int d = corners[at + 3] * 3;
        float ux = points[c] - points[a];
        float uy = points[c + 1] - points[a + 1];
        float uz = points[c + 2] - points[a + 2];
        float vx = points[d] - points[b];
        float vy = points[d + 1] - points[b + 1];
        float vz = points[d + 2] - points[b + 2];
        NORMAL.set(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx);
    }

    /** @param reversed the other side of a sheet */
    private static void surface(BakedRig rig, Layer layer, int quad, int side, int light, float slide, boolean plain,
                                boolean reversed, VertexConsumer out) {
        int first = quad * 4;
        float shine = 1;
        Vector3f normal = UP;
        boolean lit = !layer.glow && !plain;
        if (lit || layer.rim != null) {
            faceNormal(rig.points, layer.corners, first);
            NORMAL.x *= side;
            if (layer.rim != null) {
                shine = rim(rig, layer.corners[first] * 3, side, "fade".equals(layer.rim));
            }
            if (lit) {
                normal = NORMAL.mul(NORMALS).normalize();
            }
        }
        int coords = lit ? light : LightCoordsUtil.FULL_BRIGHT;
        for (int i = 0; i < 4; i++) {
            int corner = first + (side < 0 != reversed ? 3 - i : i);
            int at = layer.corners[corner] * 3;
            int color = mixed[layer.paint[corner]];
            if (layer.rim != null) {
                color = color & 0xFFFFFF | Math.round((color >>> 24) * shine) << 24;
            }
            if (plain) {
                out.addVertex(placed[at], placed[at + 1], placed[at + 2]).setColor(color);
                continue;
            }
            if (lit && layer.smooth) {
                normal = NORMAL.set(smooth[at] * side, smooth[at + 1], smooth[at + 2]).mul(NORMALS).normalize();
            }
            float u = layer.uv ? layer.uvs[corner * 2] : 0.5f;
            float v = layer.uv ? layer.uvs[corner * 2 + 1] + slide : 0.5f;
            out.addVertex(placed[at], placed[at + 1], placed[at + 2], color, u, v, OverlayTexture.NO_OVERLAY, coords,
                    normal.x, normal.y, normal.z);
        }
    }

    /** How much of a face is left where it is seen at this angle. */
    private static float rim(BakedRig rig, int at, int side, boolean fade) {
        float x = EYE.x;
        float y = EYE.y;
        float z = EYE.z;
        if (!flatView) {
            x -= rig.points[at] * side;
            y -= rig.points[at + 1];
            z -= rig.points[at + 2];
        }
        float length = (float) Math.sqrt((x * x + y * y + z * z) * NORMAL.lengthSquared());
        float straight = Math.abs(x * NORMAL.x + y * NORMAL.y + z * NORMAL.z) / Math.max(length, 1e-6f);
        return fade ? 0.12f + 0.88f * straight : (1 - straight) * (1 - straight);
    }

    /** A ribbon goes from its first corner to its third; a dot has its middle in all four. */
    private static void facing(BakedRig rig, Layer layer, int quad, int side, float slide, boolean plain, VertexConsumer out) {
        float[] points = rig.points;
        int first = quad * 4;
        int a = layer.corners[first] * 3;
        int b = layer.corners[first + 2] * 3;
        float half = layer.sizes[quad * 2] / 2;
        float grown = layer.sizes[quad * 2 + 1] / layer.sizes[quad * 2];
        float ax = points[a] * side;
        float bx = points[b] * side;
        float ex = flatView ? EYE.x : EYE.x - (ax + bx) / 2;
        float ey = flatView ? EYE.y : EYE.y - (points[a + 1] + points[b + 1]) / 2;
        float ez = flatView ? EYE.z : EYE.z - (points[a + 2] + points[b + 2]) / 2;
        float dx = bx - ax;
        float dy = points[b + 1] - points[a + 1];
        float dz = points[b + 2] - points[a + 2];
        boolean dot = "dot".equals(layer.face);
        if (dot) {
            // Any direction does; up keeps a square upright.
            dx = 0;
            dy = 0;
            dz = 1;
        }
        float wx = dy * ez - dz * ey;
        float wy = dz * ex - dx * ez;
        float wz = dx * ey - dy * ex;
        float scale = half / Math.max((float) Math.sqrt(wx * wx + wy * wy + wz * wz), 1e-6f);
        wx *= scale;
        wy *= scale;
        wz *= scale;
        if (dot) {
            dx = ey * wz - ez * wy;
            dy = ez * wx - ex * wz;
            dz = ex * wy - ey * wx;
            scale = half / Math.max((float) Math.sqrt(dx * dx + dy * dy + dz * dz), 1e-6f);
            dx *= scale;
            dy *= scale;
            dz *= scale;
        } else {
            dx = 0;
            dy = 0;
            dz = 0;
        }
        corner(0, ax - dx - wx, points[a + 1] - dy - wy, points[a + 2] - dz - wz);
        corner(1, ax - dx + wx, points[a + 1] - dy + wy, points[a + 2] - dz + wz);
        corner(2, bx + dx + wx * grown, points[b + 1] + dy + wy * grown, points[b + 2] + dz + wz * grown);
        corner(3, bx + dx - wx * grown, points[b + 1] + dy - wy * grown, points[b + 2] + dz - wz * grown);
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 4; i++) {
                int k = pass == 0 ? i : 3 - i;
                int color = mixed[layer.paint[first + k]];
                if (plain) {
                    out.addVertex(QUAD[k * 3], QUAD[k * 3 + 1], QUAD[k * 3 + 2]).setColor(color);
                } else {
                    float u = layer.uv ? layer.uvs[(first + k) * 2] : 0.5f;
                    float v = layer.uv ? layer.uvs[(first + k) * 2 + 1] + slide : 0.5f;
                    out.addVertex(QUAD[k * 3], QUAD[k * 3 + 1], QUAD[k * 3 + 2], color, u, v, OverlayTexture.NO_OVERLAY,
                            LightCoordsUtil.FULL_BRIGHT, UP.x, UP.y, UP.z);
                }
            }
        }
    }

    private static void corner(int index, float x, float y, float z) {
        MATRIX.transformPosition(x, y, z, POINT);
        QUAD[index * 3] = POINT.x;
        QUAD[index * 3 + 1] = POINT.y;
        QUAD[index * 3 + 2] = POINT.z;
    }
}
