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
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.client.core.perf.Perf;

/**
 * The wings of the game's own ender dragon: per side two boxes for the bones and two flat sheets of skin, with one
 * hinge in between, in the sizes of vanilla's {@code EnderDragonModel} and with its texture, see {@link VanillaDragonTint}.
 *
 * <p>The dragon lies in the air and the wearer stands, so its wings are turned upright: what trails behind the dragon
 * hangs down here, and its beat up and down goes back and forth.
 */
final class VanillaDragonWings {

    /** The length of one bone in the dragon's pixels, and of the texture's sides. */
    static final float SPAN = 56;
    private static final float SHEET = 256;
    /** One of the dragon's pixels in those of the wearer. */
    static final float SCALE = 0.28f;
    /** Where the bone starts, partly inside the back but clear of the arms at the smallest angle. */
    private static final Vector3f SHOULDER = new Vector3f(1.8f, -2.5f, 20.6f);

    /** The colours run along the wing, so every face is cut into this many pieces. */
    private static final int PIECES = 8;
    /** As in {@link DragonRenderer}. */
    private static final float HUE_PER_PIXEL = 0.35f / 32;
    private static final float SLANT_BACK = 30;
    private static final float SLANT = 0.75f;

    /** Degrees the bones stand above the horizon. */
    private static final float RAISE = 12;
    private static final float LOWEST = -24;
    /** Degrees the skin hangs away from the legs, the middle of the dragon's own twist. */
    private static final float TILT = -7;
    /** Degrees the outer half points further to the front than the inner one; open, and folded for sneaking. */
    private static final float BEND = 15;
    private static final float FOLDED_BEND = 90;
    /** Further back than this the two wings would meet. */
    private static final float FARTHEST_BACK = -78;
    /** Further to the front the thick bone would lie in the arms; it gets there softly. */
    private static final float FARTHEST_FRONT = -2;
    private static final float FRONT_SOFT = 8;
    private static final float OFF_ARMS = -62;
    /** The beat, in degrees. As with the dragon, the outer half is this many radians ahead of the inner one. */
    private static final float BEAT = 7;
    private static final float TIP_BEAT = 8;
    private static final float TIP_LEAD = 2;

    /** Values per corner: x, y, z in the wearer's pixels from the joint, u, v. */
    static final int STRIDE = 5;

    /** @param corners four per quad; the skin comes first, the bone from quad {@code bone} on */
    record Half(float[] corners, int bone) {
        int quads() {
            return corners.length / (4 * STRIDE);
        }
    }

    static final Half INNER = half(8, 88, 88);
    static final Half OUTER = half(4, 136, 144);

    // Scratch objects, render thread only.
    private static final Matrix4f BASE = new Matrix4f();
    private static final Matrix3f BASE_NORMAL = new Matrix3f();
    private static final Matrix4f[] JOINTS = {new Matrix4f(), new Matrix4f()};
    private static final Vector3f[] CORNERS = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private static final Vector3f NORMAL = new Vector3f();
    private static final Vector3f DIAGONAL = new Vector3f();

    private VanillaDragonWings() {
    }

    // ------------------------------------------------------------------ shape

    /** @param thick of the bone, whose box is unfolded at 112, {@code boneV}; the skin's square is at 0, {@code skinV} */
    private static Half half(int thick, int boneV, int skinV) {
        List<float[]> quads = new ArrayList<>();
        // The upper side of the skin is empty in the texture: the lower one is seen from both sides.
        lengthwise(quads, 0, 2 + SPAN, 0, 2, 0, skinV, skinV + SPAN);
        int bone = quads.size();
        float r = thick / 2f;
        float u = 112 + thick;
        lengthwise(quads, -r, r, -r, -r, u, boneV, boneV + thick);
        lengthwise(quads, r, -r, r, r, u + SPAN, boneV + thick, boneV);
        lengthwise(quads, -r, -r, r, -r, u, boneV + thick, boneV + 2 * thick);
        lengthwise(quads, -r, r, r, r, u + thick + SPAN, boneV + thick, boneV + 2 * thick);
        for (int end = 0; end < 2; end++) {
            float x = end * SPAN;
            float at = end == 0 ? u + SPAN : 112;
            float turn = end == 0 ? r : -r;
            quads.add(new float[] {x, -r, turn, at + thick, boneV + thick, x, -r, -turn, at, boneV + thick,
                    x, r, -turn, at, boneV + 2 * thick, x, r, turn, at + thick, boneV + 2 * thick});
        }
        float[] corners = new float[quads.size() * 4 * STRIDE];
        for (int i = 0; i < corners.length; i++) {
            float value = quads.get(i / (4 * STRIDE))[i % (4 * STRIDE)];
            corners[i] = switch (i % STRIDE) {
                case 0, 1 -> value * SCALE;
                case 2 -> -value * SCALE;   // the dragon's back end is the wearer's lower one
                default -> value / SHEET;
            };
        }
        return new Half(corners, bone);
    }

    /**
     * A face along the whole bone. y points to the dragon's belly and z to its tail.
     *
     * @param u the left end of its piece of the texture; {@code v0} belongs to y0, z0
     */
    private static void lengthwise(List<float[]> quads, float y0, float z0, float y1, float z1, float u, float v0, float v1) {
        for (int i = 0; i < PIECES; i++) {
            // The rear side is the only one whose piece of the texture begins at the joint, and it is seen from behind.
            boolean rear = y0 != y1 && z0 > 0;
            float a = SPAN * (rear ? i + 1 : i) / PIECES;
            float b = SPAN * (rear ? i : i + 1) / PIECES;
            float ua = u + (rear ? a : SPAN - a);
            float ub = u + (rear ? b : SPAN - b);
            quads.add(new float[] {a, y0, z0, ua, v0, b, y0, z0, ub, v0, b, y1, z1, ub, v1, a, y1, z1, ua, v1});
        }
    }

    // ------------------------------------------------------------------ movement

    /** From the joints of the right wing's two halves to the wings' space. */
    static void pose(Matrix4f[] joints, WingAnimator animator, WingSettings settings) {
        float farthest = FARTHEST_BACK + SLANT_BACK * animator.stroke.slanted();   // the stroke folds it back by itself
        float sweep = Math.max(farthest, animator.sweepAt(0, settings) + BEAT * (1 - 0.6f * animator.armSwing()) * animator.sway(0, settings));
        float over = Math.max(0, sweep - FARTHEST_FRONT + FRONT_SOFT);
        sweep += FRONT_SOFT * (1 - (float) Math.exp(-over / FRONT_SOFT)) - over;
        float lift = Math.max(LOWEST, RAISE + animator.flapAt(0, settings));
        // The bone is thicker than other wings' arms, so it is out of the way of the wearer's as soon as they swing.
        sweep = Math.min(sweep, OFF_ARMS * animator.tucked());
        // Next to swinging arms the wing stays long and lies behind them.
        float folded = (1 - animator.unfolded(settings)) * (1 - animator.armSwing()) * (1 - animator.stroke.slanted());
        float bend = BEND + (FOLDED_BEND - BEND) * folded + TIP_BEAT * animator.sway(-TIP_LEAD, settings);
        animator.stroke.wing(joints[0], SHOULDER, SLANT_BACK, SLANT, 0)
                .translate(SHOULDER)
                .rotateZ((float) Math.toRadians(sweep))
                .rotateY((float) Math.toRadians(-lift))
                .rotateX((float) Math.toRadians(TILT));
        joints[1].set(joints[0]).translate(SPAN * SCALE, 0, 0)
                .rotateZ((float) Math.toRadians(Math.max(farthest - sweep, bend)));
    }

    // ------------------------------------------------------------------ drawing

    /**
     * Into a cutout buffer that shows and lights both sides of a face, with the dragon's texture or
     * {@link VanillaDragonTint} for the player's own colours.
     *
     * @param alpha 0..255, below 255 only while the wings are faded
     */
    static void draw(WingRig rig, int light, int alpha, PoseStack.Pose pose, VertexConsumer out) {
        try (Perf.Section perf = Perf.hud("wardrobe.wings")) {
            WingRenderer.mounted(WingRenderer.wearerSpace(BASE, pose), rig.style, rig.back, rig.size, rig.settings);
            WingRenderer.wearerNormals(BASE_NORMAL, pose);
            pose(JOINTS, rig.animator, rig.settings);
            for (int side = 1; side >= -1; side -= 2) {
                draw(INNER, JOINTS[0], 0, side, rig, light, alpha, out);
                draw(OUTER, JOINTS[1], SPAN * SCALE, side, rig, light, alpha, out);
            }
        }
    }

    private static void draw(Half half, Matrix4f joint, float before, int side, WingRig rig, int light, int alpha,
                             VertexConsumer out) {
        boolean tinted = !rig.settings.originalColors;
        for (int quad = 0; quad < half.quads(); quad++) {
            // The skin's sheet also shows the thin bones painted on it.
            for (int field = tinted && quad >= half.bone ? 1 : 0; field < (tinted ? 2 : 1); field++) {
                quad(half.corners, quad * 4 * STRIDE, joint, before, side, rig, tinted, field, light, alpha, out);
            }
        }
    }

    private static void quad(float[] c, int first, Matrix4f joint, float before, int side, WingRig rig, boolean tinted,
                             int field, int light, int alpha, VertexConsumer out) {
        for (int k = 0; k < 4; k++) {
            int at = first + k * STRIDE;
            joint.transformPosition(c[at], c[at + 1], c[at + 2], CORNERS[k]);
            CORNERS[k].x *= side;
        }
        CORNERS[2].sub(CORNERS[0], NORMAL).cross(CORNERS[3].sub(CORNERS[1], DIAGONAL)).mul(side);
        BASE_NORMAL.transform(NORMAL).normalize();
        for (int k = 0; k < 4; k++) {
            int corner = side > 0 ? k : 3 - k;   // the mirror image still has to face out
            int at = first + corner * STRIDE;
            Vector3f point = BASE.transformPosition(CORNERS[corner]);
            int rgb = tinted ? color(rig, field, before + c[at]) : 0xFFFFFF;
            float v = tinted ? (c[at + 4] + field) / 2 : c[at + 4];
            out.addVertex(point.x, point.y, point.z, rgb & 0xFFFFFF | alpha << 24, c[at + 3], v,
                    OverlayTexture.NO_OVERLAY, light, NORMAL.x, NORMAL.y, NORMAL.z);
        }
    }

    /** @param field 0 the skin, 1 the bones */
    private static int color(WingRig rig, int field, float away) {
        WingSettings settings = rig.settings;
        return field == 1 && !settings.bonesFollowPalette ? settings.boneColor
                : WingPalette.sample(rig.colors, rig.colorCount, -away * HUE_PER_PIXEL - rig.chroma, 1, 1);
    }
}
