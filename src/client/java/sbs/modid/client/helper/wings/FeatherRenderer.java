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
 * Draws the painted wings and the particles into a cutout buffer that culls back faces.
 * Every normal is the wearer's "up" (see {@link WingRenderer}), and every face is written once per side:
 * the type without culling turns the normal round for back faces, which left one wing half as bright.
 */
final class FeatherRenderer {

    private static final int WHITE = 0xFFFFFF;
    /** Where the corners of a quad start, for its front and then its back. */
    private static final int[] BOTH_SIDES = {0, 5, 10, 15, 15, 10, 5, 0};
    /** Of the four fields of a tint texture; the same numbers as in make_wings.py. */
    private static final float[] SATURATION = {0.95f, 0.7f, 0.4f, 0.12f};
    private static final float HUE_PER_PIXEL = 0.012f;
    private static final float HUE_PER_ARM = 0.35f;
    private static final float CHAIN_SWAY = 0.12f;
    /** Cells of the particle sheet. */
    private static final int COLUMNS = 8;
    private static final int ROWS = 3;

    // Scratch objects, render thread only.
    private static final Matrix4f BASE = new Matrix4f();
    private static final Matrix4f SIDE = new Matrix4f();
    /** The same, turned by the stroke. */
    private static final Matrix4f ROWED = new Matrix4f();
    private static final Matrix4f BACK = new Matrix4f();
    private static final Matrix4f PART = new Matrix4f();
    private static final Vector3f POINT = new Vector3f();
    private static final Vector3f UP = new Vector3f();

    private FeatherRenderer() {
    }

    /**
     * Draws one half of the wings; the two halves have a texture each.
     *
     * @param tinted {@code true} for the parts that take the palette's colours, {@code false} for those in
     *               painted colours, which are all of them while the wings keep their original look
     */
    static void drawWings(FeatherWings wings, WingRig rig, boolean tinted, int light, int alpha, PoseStack.Pose pose,
                          VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.wings")) {
            WingRenderer.mounted(WingRenderer.wearerSpace(BASE, pose), rig.style, rig.back, rig.size, rig.settings);
            UP.set(0, -1, 0).mul(pose.normal()).normalize();
            int shine = Math.round(255 * rig.light) * 0x010101 | alpha << 24;
            int plain = WHITE | alpha << 24;
            for (int side = -1; side <= 1; side += 2) {
                FeatherWings.shoulder(SIDE.identity(), side);
                FeatherWings.shoulder(ROWED, side, rig.animator);
                for (int i = 0; i < wings.pieces.size(); i++) {
                    FeatherWings.Piece piece = wings.pieces.get(i);
                    if (tinted != (piece.tint() && !rig.settings.originalColors)) {
                        continue;
                    }
                    FeatherWings.place(PART.set(ROWED), piece, rig.animator, rig.settings);
                    int lightCoords = piece.glow() ? LightCoordsUtil.FULL_BRIGHT : light;
                    float level = piece.glow() ? rig.light : 1;
                    float hue = HUE_PER_ARM * (1 - piece.s()) - rig.chroma;
                    for (float[] quad : piece.quads()) {
                        if (tinted) {
                            tintedQuad(quad, rig, hue, level, lightCoords, alpha, out);
                        } else {
                            quad(quad, piece.glow() ? shine : plain, lightCoords, out);
                        }
                    }
                }
                for (int i = 0; i < wings.chains.size(); i++) {
                    chain(wings.chains.get(i), i, rig, tinted, light, plain, shine, out);
                }
            }
        }
    }

    /** Chains hang straight down whatever the wing does, and stream backwards while the wearer runs. */
    private static void chain(FeatherWings.Chain chain, int index, WingRig rig, boolean tinted, int light,
                              int plain, int shine, VertexConsumer out) {
        FeatherWings.joint(PART.identity(), chain.s(), chain.off(), rig.animator, rig.settings)
                .transformPosition(0, 0, 0, POINT);
        // The chain hangs from where the arm is now, and does not turn with it.
        ROWED.transformPosition(POINT);
        SIDE.invert(BACK).transformPosition(POINT);
        float x = POINT.x;
        float y = POINT.y;
        float z = POINT.z;
        float stream = rig.animator.stream();
        float back = (float) Math.sin(stream) * chain.step();
        float down = (float) Math.cos(stream) * chain.step();
        int count = chain.links() + (chain.charm() == null ? 0 : 1);
        for (int q = 0; q < count; q++) {
            boolean charm = q == chain.links();
            if (tinted != (charm && !rig.settings.originalColors)) {
                continue;
            }
            float sway = CHAIN_SWAY * q * rig.animator.sway(index + q * 0.25f, rig.settings);
            PART.set(SIDE).translate(x + sway, y - back * q, z - down * q).rotateX(-stream);
            if (!charm) {
                PART.rotateZ((float) Math.toRadians(q % 2 == 0 ? -chain.turn() / 2 : chain.turn() / 2));
            }
            if (tinted) {
                tintedQuad(chain.charm(), rig, HUE_PER_ARM * (1 - chain.s()) - rig.chroma, rig.light,
                        LightCoordsUtil.FULL_BRIGHT, plain >>> 24, out);
                continue;
            }
            quad(charm ? chain.charm() : chain.link(), charm ? shine : plain,
                    charm ? LightCoordsUtil.FULL_BRIGHT : light, out);
        }
    }

    /**
     * The same face once per {@link #SATURATION}. The tint texture holds the painting in grey, split into
     * four fields by how pale the paint was, and no pixel is in two of them, so nothing overlaps.
     */
    private static void tintedQuad(float[] q, WingRig rig, float hue, float level, int light, int alpha,
                                   VertexConsumer out) {
        for (int layer = 0; layer < SATURATION.length; layer++) {
            for (int at : BOTH_SIDES) {
                int color = WingPalette.sample(rig.colors, rig.colorCount, hue + q[at] * HUE_PER_PIXEL,
                        SATURATION[layer], level) & WHITE | alpha << 24;
                point(q, at);
                out.addVertex(POINT.x, POINT.y, POINT.z, color, (q[at + 3] + layer % 2) / 2,
                        (q[at + 4] + layer / 2) / 2, OverlayTexture.NO_OVERLAY, light, UP.x, UP.y, UP.z);
            }
        }
    }

    /** Sets {@link #POINT} to a corner in the buffer's space. {@link #PART} leads into the wings' own. */
    private static void point(float[] q, int at) {
        PART.transformPosition(q[at], q[at + 1], q[at + 2], POINT);
        BASE.transformPosition(POINT);
    }

    private static void quad(float[] q, int color, int light, VertexConsumer out) {
        for (int at : BOTH_SIDES) {
            point(q, at);
            out.addVertex(POINT.x, POINT.y, POINT.z, color, q[at + 3], q[at + 4], OverlayTexture.NO_OVERLAY,
                    light, UP.x, UP.y, UP.z);
        }
    }

    /** @param pose the whole model's, not the body's: the particles do not lean when the wearer does */
    static void drawParticles(WingRig rig, boolean wings, boolean aura, int alpha, PoseStack.Pose pose, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.particles")) {
            BodyParticles particles = rig.particles;
            WingRenderer.wearerSpace(BASE, pose);
            UP.set(0, -1, 0).mul(pose.normal()).normalize();
            for (int i = 0; i < particles.count(); i++) {
                float half = particles.halfSize(i);
                if (half <= 0 || !(particles.aura[i] ? aura : wings)) {
                    continue;
                }
                particles.position(i, POINT);
                PART.set(BASE).translate(POINT).rotateZ(particles.yaw[i]).rotateY(particles.roll[i]);
                int rgb = !particles.aura[i] ? particles.color[i]
                        : WingPalette.sample(rig.auraColors, rig.auraColorCount, particles.hue[i] - rig.auraChroma, 1, 1);
                int color = rgb & WHITE | alpha << 24;
                float u = (particles.cell[i] % COLUMNS) / (float) COLUMNS;
                float v = (particles.cell[i] / COLUMNS) / (float) ROWS;
                corner(-half, -half, u, v + 1f / ROWS, color, out);
                corner(half, -half, u + 1f / COLUMNS, v + 1f / ROWS, color, out);
                corner(half, half, u + 1f / COLUMNS, v, color, out);
                corner(-half, half, u, v, color, out);
                corner(-half, half, u, v, color, out);
                corner(half, half, u + 1f / COLUMNS, v, color, out);
                corner(half, -half, u + 1f / COLUMNS, v + 1f / ROWS, color, out);
                corner(-half, -half, u, v + 1f / ROWS, color, out);
            }
        }
    }

    private static void corner(float x, float z, float u, float v, int color, VertexConsumer out) {
        PART.transformPosition(x, 0, z, POINT);
        out.addVertex(POINT.x, POINT.y, POINT.z, color, u, v, OverlayTexture.NO_OVERLAY,
                LightCoordsUtil.FULL_BRIGHT, UP.x, UP.y, UP.z);
    }
}
