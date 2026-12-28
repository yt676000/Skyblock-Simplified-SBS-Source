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
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import sbs.modid.client.core.perf.Perf;

/** Writes one part of the armour into a cutout buffer that culls back faces. */
final class ArmorRenderer {

    // Scratch object, render thread only.
    private static final Vector3f POINT = new Vector3f();

    private ArmorRenderer() {
    }

    /**
     * @param tinted takes the chosen colours from the tint texture instead of the painted ones
     * @param alpha  0..255, below 255 only while Own Player Transparency fades the wearer
     * @param up     the wearer's "up", used as every normal (see {@link WingRenderer})
     */
    static void draw(ArmorMesh.Part part, ArmorRig rig, boolean tinted, int light, int alpha, Vector3f up,
                     PoseStack.Pose pose, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.armor")) {
            Matrix4fc matrix = pose.pose();
            int lightCoords = part.metal() ? light : LightCoordsUtil.FULL_BRIGHT;
            int level = part.metal() ? 256 : rig.light;
            for (int quad = 0; quad < part.quads(); quad++) {
                int shade = part.shade()[quad] * level >> 8;
                if (!tinted) {
                    quad(part, quad, null, 0, shade, lightCoords, alpha, up, matrix, out);
                    continue;
                }
                for (int field = 0; field < ArmorRig.FIELDS; field++) {
                    if ((part.fields()[quad] >> field & 1) != 0) {
                        quad(part, quad, rig, field, shade, lightCoords, alpha, up, matrix, out);
                    }
                }
            }
        }
    }

    /** @param rig {@code null} for the painted colours */
    private static void quad(ArmorMesh.Part part, int quad, ArmorRig rig, int field, int shade, int light, int alpha,
                             Vector3f up, Matrix4fc matrix, VertexConsumer out) {
        float[] c = part.corners();
        for (int corner = quad * 4; corner < quad * 4 + 4; corner++) {
            int at = corner * ArmorMesh.STRIDE;
            float u = c[at + 3];
            float v = c[at + 4];
            int rgb = 0xFFFFFF;
            if (rig != null) {
                rgb = rig.tint(field, part.hue()[corner]);
                u = (u + field % 2) / 2;
                v = (v + field / 2) / 2;
            }
            matrix.transformPosition(c[at], c[at + 1], c[at + 2], POINT);
            out.addVertex(POINT.x, POINT.y, POINT.z, shaded(rgb, shade) | alpha << 24, u, v,
                    OverlayTexture.NO_OVERLAY, light, up.x, up.y, up.z);
        }
    }

    /** @param shade 0..256 */
    static int shaded(int rgb, int shade) {
        return (rgb & 0xFF00FF) * shade >>> 8 & 0xFF00FF | (rgb & 0x00FF00) * shade >>> 8 & 0x00FF00;
    }
}
