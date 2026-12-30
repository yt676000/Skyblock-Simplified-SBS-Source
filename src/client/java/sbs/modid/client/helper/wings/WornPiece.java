/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import org.joml.Matrix4f;

/** One worn {@link BakedModel}: how it moves, which colours it has and where on the wearer it sits. Render thread only. */
final class WornPiece {
    final BakedRig rig;
    /** The colours of the right side and of the left one, 0xRRGGBB. */
    final int[] colors = new int[Math.max(WingPalette.MAX_CUSTOM_COLORS, 16)];
    final int[] colorsLeft = new int[colors.length];
    int colorCount = 1;
    int colorCountLeft = 1;
    /** 0..1, how far the colours have run. */
    float chroma;
    /** 0..1, how bright the shining parts are. */
    float light = 1;
    /** The same for the {@link BakedModel.Layer#core}. */
    float coreLight = 1;
    /** The core's own colour, 0xRRGGBB; -1 = it has those of the rest. */
    int coreColor = -1;
    /** In the wearer's colours instead of the designed ones. */
    boolean recolored;
    private float size = 1;
    private float behind;
    private float up;
    private float turn;
    private final float pivotY;
    private final float pivotZ;

    /** @param pivotY see {@code pivotZ}: the point the size grows around, where the piece touches the wearer */
    WornPiece(BakedModel model, float pivotY, float pivotZ) {
        rig = new BakedRig(model);
        this.pivotY = pivotY;
        this.pivotZ = pivotZ;
    }

    /** @param chromaStep how far the colours run on in this frame */
    void colors(PaletteSettings settings, boolean original, float chromaStep, float light) {
        BakedModel.Header head = rig.model.head;
        recolored = !original;
        if (original) {
            colorCount = copy(head.palette, colors);
            colorCountLeft = copy(head.paletteLeft == null ? head.palette : head.paletteLeft, colorsLeft);
        } else {
            colorCount = settings.palette().fill(settings, colors);
            colorCountLeft = settings.palette().fill(settings, colorsLeft);
        }
        chroma = runs() ? (chroma + chromaStep) % 1 : 0;
        this.light = Math.clamp(light, 0, 1);
        coreLight = this.light;
        coreColor = -1;
    }

    /** Lights the core apart from the rest; call it after {@link #colors}. */
    void core(int color, float light) {
        coreColor = color;
        coreLight = Math.clamp(light, 0, 1);
    }

    /** Some were designed in colours that stand still. */
    boolean runs() {
        return recolored || rig.model.head.run;
    }

    private static int copy(int[] from, int[] to) {
        System.arraycopy(from, 0, to, 0, from.length);
        return from.length;
    }

    /** Size, and how far it is moved away from the wearer's back and up. */
    void place(float size, float behind, float up) {
        this.size = size;
        this.behind = behind;
        this.up = up;
    }

    /** Turned around the neck, against the head it hangs on; up is positive, in degrees. */
    void look(float degrees) {
        turn = (float) Math.toRadians(degrees);
    }

    /** From the piece's own space to the wearer's. */
    Matrix4f mounted(Matrix4f matrix) {
        if (turn != 0) {
            matrix.translate(0, 0, 24).rotateX(turn).translate(0, 0, -24);
        }
        return matrix.translate(0, pivotY - behind, pivotZ + up).scale(size).translate(0, -pivotY, -pivotZ);
    }
}
