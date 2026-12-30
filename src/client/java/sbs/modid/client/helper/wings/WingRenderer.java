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
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.client.core.perf.Perf;

import java.util.List;

/**
 * Writes the wing mesh into a vertex buffer. The pose handed in is the player's body part: origin at
 * the neck, y down, z to the back, one unit per block.
 *
 * <p><b>How the lit parts glow.</b> They are drawn with the same solid render type as the metal, so
 * they need no second pass and no sorting. Two inputs make them ignore the world's light: the light
 * coordinates are full brightness, and the normal is the wearer's "up" instead of the face's own, the
 * direction both of vanilla's light sources shine from.
 */
final class WingRenderer {

    private static final int SILVER = 0xB8C0CC;
    private static final int DARK = 0x23262E;

    private static final float PIXEL = 1 / 16f;
    /** The point the size setting scales around: where the pack touches the back. */
    static final float PIVOT_Y = -2;
    static final float PIVOT_Z = 18;

    /** Mesh space (x sideways, y to the front, z up from the feet) to the body part's space. */
    private static final Matrix4f BODY_FROM_MESH = new Matrix4f(
            -PIXEL, 0, 0, 0,
            0, 0, -PIXEL, 0,
            0, -PIXEL, 0, 0,
            0, 24 * PIXEL, 0, 1);
    private static final Matrix3f BODY_NORMAL_FROM_MESH = new Matrix3f(
            -1, 0, 0,
            0, 0, -1,
            0, -1, 0);

    static final float BARE_BACK = 2;
    /** How far the pack stands closer to a bare back than it was drawn. */
    private static final float PACK_NEAR = 3;
    /** Folded back this far at the pack, a metal arm has no room for its knee. */
    private static final float TUCK = (float) Math.toRadians(WingAnimator.BLADE_TUCK);

    /**
     * In flight the blades stand open like a peacock's wheel, to both sides and never together behind the wearer, so the
     * fan as a whole is hardly slanted and folded back; every blade turns by itself instead.
     */
    private static final float FAN_SLANT = 0.12f;
    private static final float FAN_BACK = 13;
    /** In flight the metal arm goes back and up from the pack, and forwards again from its first hinge. */
    private static final float KNEE_BACK = (float) Math.toRadians(20);
    private static final float KNEE_UP = (float) Math.toRadians(10);
    /** Folded further back than this in all, the blades of both sides would meet behind the head. */
    private static final float FARTHEST_BACK = 75;

    /** How far the hinges of a blade close on the way up, in radians: the first one up, the second one down. */
    private static final float[] HINGE_FOLD = {0, (float) Math.toRadians(22), (float) Math.toRadians(-38)};

    // Scratch objects, render thread only.
    private static final Matrix4f BASE = new Matrix4f();
    private static final Matrix4f PACK = new Matrix4f();
    private static final Matrix4f PART = new Matrix4f();
    private static final Matrix4f BLADE = new Matrix4f();
    private static final Matrix4f LINK = new Matrix4f();
    private static final Matrix3f LINK_NORMAL = new Matrix3f();
    private static final Matrix3f TURN_ONLY = new Matrix3f();
    private static final Vector3f SHOULDER = new Vector3f();
    private static final Matrix3f BASE_NORMAL = new Matrix3f();
    private static final Matrix3f PART_NORMAL = new Matrix3f();
    private static final Vector3f POINT = new Vector3f();
    private static final Vector3f NORMAL = new Vector3f();
    private static final Vector3f UP = new Vector3f();

    private WingRenderer() {
    }

    /** Sets {@code out} to the way from the wearer's space (x sideways, y front, z up, pixels) to the pose. */
    static Matrix4f wearerSpace(Matrix4f out, PoseStack.Pose pose) {
        return out.set(pose.pose()).mul(BODY_FROM_MESH);
    }

    /** The same for normals. */
    static Matrix3f wearerNormals(Matrix3f out, PoseStack.Pose pose) {
        return out.set(pose.normal()).mul(BODY_NORMAL_FROM_MESH);
    }

    /**
     * From the wearer's space to that of the wings, without the cyber wings' pack: height, distance to the back and size.
     *
     * @param back how far behind the wearer's middle the back ends, {@link #BARE_BACK} without cape and armour
     */
    static Matrix4f mounted(Matrix4f matrix, WingStyle style, float back, float size, WingSettings settings) {
        float behind = style == WingStyle.CYBER ? packShift(back, settings)
                : back - BARE_BACK + settings.distance();
        return shifted(matrix, behind, size, settings);
    }

    private static Matrix4f shifted(Matrix4f matrix, float behind, float size, WingSettings settings) {
        return matrix.translate(0, PIVOT_Y - behind, PIVOT_Z + settings.height()).scale(size).translate(0, -PIVOT_Y, -PIVOT_Z);
    }

    /** How far the cyber wings' pack stands behind the place it was drawn at. It never moves: it sits on the back. */
    static float packShift(float back, WingSettings settings) {
        return settings.distance() - Math.max(0, PACK_NEAR - (back - BARE_BACK));
    }

    /** @param alpha 0..255, below 255 only while Own Player Transparency fades the wearer */
    static void draw(WingRig rig, int light, int alpha, PoseStack.Pose pose, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.wings")) {
            mounted(wearerSpace(BASE, pose), rig.style, rig.back, rig.size, rig.settings);
            wearerNormals(BASE_NORMAL, pose);
            UP.set(0, -1, 0).mul(pose.normal()).normalize();

            if (rig.settings.showCore) {
                drawPack(rig, light, alpha, pose, out);
            }
            float tuck = (float) Math.toRadians(rig.animator.bladesTucked());
            for (int blade = 0; blade < WingMesh.BLADES_PER_SIDE; blade++) {
                for (int side = -1; side <= 1; side += 2) {
                    PART_NORMAL.set(BASE_NORMAL).scale(side, 1, 1);
                    PART.set(BASE).scale(side, 1, 1);
                    for (int link = 0; link < WingMesh.LINKS; link++) {
                        link(rig.animator.stroke, blade, link, rig.sweep[blade], rig.angle[blade], tuck, BLADE);
                        LINK_NORMAL.set(PART_NORMAL).mul(BLADE.get3x3(TURN_ONLY));
                        quads(WingMesh.link(blade, link), rig, light, alpha, LINK.set(PART).mul(BLADE), LINK_NORMAL, side < 0, out);
                    }
                }
            }
        }
    }

    private static void drawPack(WingRig rig, int light, int alpha, PoseStack.Pose pose, VertexConsumer out) {
        float pack = packShift(rig.back, rig.settings);
        shifted(wearerSpace(PACK, pose), pack, rig.size, rig.settings);
        quads(WingMesh.core(), rig, light, alpha, PACK, BASE_NORMAL, false, out);
        // The spine reaches from the pack to the back, however far away that is.
        float length = (-WingMesh.PACK_Y + PIVOT_Y) + pack / rig.size;
        PART.set(PACK).translate(0, WingMesh.PACK_Y, 0).scale(1, Math.max(0, length), 1);
        quads(WingMesh.spine(), rig, light, alpha, PART, BASE_NORMAL, false, out);
    }

    /**
     * Where a stiff piece of the right wing's blade is: the blade turns at the pack, the pieces at their hinges.
     *
     * @param sweep around the upright axis, {@code angle} above the horizon, in radians
     * @param tuck  how much further the metal arm folds back, out of the way of a swinging arm
     */
    static Matrix4f link(WingStroke stroke, int blade, int link, float sweep, float angle, float tuck, Matrix4f out) {
        float x = WingMesh.ROOT_X;
        float y = WingMesh.rootY(blade);
        float z = WingMesh.rootZ(blade);
        if (stroke.active()) {
            // All blades of a side turn alike, each a little after the one above it, so they stay one fan.
            stroke.wing(out, SHOULDER.set(x, y, z), Math.min(FAN_BACK, FARTHEST_BACK + (float) Math.toDegrees(sweep)), FAN_SLANT, blade);
        } else {
            out.identity();
        }
        // Next to swinging arms there is no room for the knee.
        float knee = stroke.slanted() * Math.max(0, 1 - tuck / TUCK);
        float back = tuck + KNEE_BACK * knee;
        float up = KNEE_UP * knee;
        out.translate(x, y, z).rotateZ(sweep - back).rotateY(-angle - up);
        for (int k = 1; k <= link; k++) {
            float hingeX = WingMesh.hinge(k, 0);
            float hingeZ = WingMesh.hinge(k, 1);
            out.translate(hingeX, 0, hingeZ);
            if (k == 1) {
                out.rotateY(angle + up).rotateZ(back).rotateY(-angle);
            }
            out.rotateY(-HINGE_FOLD[k] * stroke.gathered(blade, k));
            if (k == WingMesh.LINKS - 1) {
                out.rotateX(-stroke.paddle(blade));
            }
            out.translate(-hingeX, 0, -hingeZ);
        }
        return out;
    }

    /** @param mirrored the matrix flips left and right, so the corners go in backwards to face out */
    private static void quads(List<WingMesh.Quad> quads, WingRig rig, int light, int alpha, Matrix4f matrix,
                              Matrix3f normalMatrix, boolean mirrored, VertexConsumer out) {
        for (int i = 0; i < quads.size(); i++) {
            WingMesh.Quad quad = quads.get(i);
            WingMesh.Material material = quad.material();
            boolean metal = material == WingMesh.Material.SILVER || material == WingMesh.Material.DARK;
            Vector3f normal = UP;
            int lightCoords = LightCoordsUtil.FULL_BRIGHT;
            if (metal) {
                float[] n = quad.normal();
                normal = NORMAL.set(n[0], n[1], n[2]).mul(normalMatrix).normalize();
                lightCoords = light;
            }
            int color = color(quad, rig) & 0xFFFFFF | alpha << 24;
            float[] corners = quad.corners();
            for (int corner = 0; corner < 4; corner++) {
                int at = (mirrored ? 3 - corner : corner) * 3;
                matrix.transformPosition(corners[at], corners[at + 1], corners[at + 2], POINT);
                out.addVertex(POINT.x, POINT.y, POINT.z, color, 0.5f, 0.5f, OverlayTexture.NO_OVERLAY,
                        lightCoords, normal.x, normal.y, normal.z);
            }
        }
    }

    private static int color(WingMesh.Quad quad, WingRig rig) {
        return switch (quad.material()) {
            case SILVER -> SILVER;
            case DARK -> DARK;
            case CORE -> rig.coreFollowsPalette
                    ? WingPalette.sample(rig.colors, rig.colorCount, -rig.chroma, quad.saturation(),
                            quad.brightness() * rig.light)
                    : WingPalette.sample(rig.coreColors, 1, 0, quad.saturation(), quad.brightness() * rig.light);
            // Minus: the colours run from the back out to the tips.
            case GLOW, RIM, PLATE -> WingPalette.sample(rig.colors, rig.colorCount, quad.hue() - rig.chroma,
                    quad.saturation(), quad.brightness() * rig.light);
        };
    }
}
