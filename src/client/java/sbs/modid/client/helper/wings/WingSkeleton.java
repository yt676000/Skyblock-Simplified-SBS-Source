/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;
import java.util.Arrays;
import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.client.helper.wings.BakedModel.State;

/**
 * What {@link WingStroke} turns of a {@link BakedModel}: everything but the mount on the back, as one stiff wing around
 * its shoulder. Elbow, wrist and fingers move only as far as the model's own folded pose has them, so nothing is ever bent
 * or stretched. Immutable.
 */
final class WingSkeleton {

    /**
     * How a pair moves around its shoulders.
     *
     * @param back  degrees it folds back while it is slanted in flight, out of the way of head and arms
     * @param slant share of the full slant; tall wings would lean into the head
     * @param fold  whether it has an elbow and a wrist to fold on the way back; shells, blades, rings and shards have none
     * @param tuck  degrees it folds back further than its file says while the arms swing, and {@code lift} upwards
     * @param plain whether it runs in the pose it stands in, because the file's would stretch it
     * @param floats whether nothing sits on the back, so that even the pieces next to it belong to the wing
     */
    private record Fit(float back, float slant, boolean fold, float tuck, float lift, boolean plain, boolean floats) {
        Fit(float back, float slant, boolean fold, float tuck, float lift) {
            this(back, slant, fold, tuck, lift, false, false);
        }
    }

    private static final Fit STIFF = new Fit(45, 1, false, 0, 0);
    /** Measured: as slanted as they get without touching the head or the arms, see WingClearanceTest. */
    private static final Map<String, Fit> FITS = Map.ofEntries(
            Map.entry("ender", new Fit(45, 0.75f, true, 0, 0)), Map.entry("mecha", new Fit(45, 0.75f, true, 25, 0)),
            Map.entry("demon", new Fit(45, 0.75f, false, 15, 0)), Map.entry("neon", new Fit(0, 0, false, 0, 0)),
            Map.entry("ghost", new Fit(0, 0.1f, false, 0, 0)), Map.entry("equalizer", new Fit(75, 0.75f, false, 15, 10)),
            Map.entry("galaxy", new Fit(20, 0.5f, false, 0, 0)), Map.entry("mecha_blade", new Fit(45, 0.75f, true, 25, 0)),
            Map.entry("rune", new Fit(45, 0.75f, false, 15, 15)), Map.entry("laser", new Fit(45, 0.75f, false, 30, 0)),
            Map.entry("spellbook", new Fit(30, 1, false, 15, 0)), Map.entry("moon", new Fit(0, 0.1f, false, 35, 0, true, false)),
            Map.entry("glass", new Fit(45, 1, false, 30, 0)), Map.entry("redstone", new Fit(45, 0.75f, false, 15, 0)),
            Map.entry("dragonfly", new Fit(45, 0.75f, false, 25, 15)),
            Map.entry("waterfall_slot", new Fit(45, 0.1f, false, 0, 0)), Map.entry("waterfall_jets", new Fit(45, 0.1f, false, 0, 0)),
            Map.entry("angel", new Fit(45, 0.5f, false, 25, 12)), Map.entry("raven", new Fit(45, 0.75f, false, 25, 12)),
            Map.entry("steampunk", new Fit(45, 0.75f, false, 0, 0)), Map.entry("steam_glider", new Fit(45, 0.75f, false, 15, 0)),
            Map.entry("energy_blades", new Fit(30, 0.75f, false, 0, 0)), Map.entry("silver_plates", new Fit(30, 0.75f, false, 0, 0)),
            Map.entry("bat", new Fit(45, 0.35f, false, 0, 0)), Map.entry("ice_shards", new Fit(45, 0.5f, false, 0, 0)),
            Map.entry("shattered_blades", new Fit(45, 1, false, 30, 0, false, true)));
    private static final String GLASS_BLADES = "glass_mecha_blades";
    private static final String GLASS_MECHA = "glass_mecha";

    private static final int MATRIX = 12;
    /** A part that hangs on no other and reaches out less far than this belongs to the mount, in pixels. */
    private static final float MOUNT = 4.1f;
    private static final float SAME_SIZE = 0.4f;
    /** Cosine of half the angle, 3 degrees, below which two turns are the same. */
    private static final float SAME_TURN = 0.99966f;
    private static final float ABOVE_BACK = 27;
    /** Points this much farther away than the nearest one still belong to the joint. */
    private static final float CONTACT = 0.5f;
    /** Where a wing without a point near the back is jointed. */
    private static final float[] SHOULDER = {2, -4, 20};

    private final BakedModel model;
    private final Fit fit;
    final Vector3f shoulder = new Vector3f();
    /** The points of the wing that touch the mount, whose middle the shoulder is. */
    int[] contact = {};
    private final boolean[] onWing;
    private final boolean[] still;
    private final boolean wings;
    final int upperArm;
    private final int elbow;
    /** For every point 0 = no beam of light, else its share of the way from the middle to the wing. */
    private final float[] beam;
    /** The bone and the point of the wing that hold the beams, -1 for none. */
    private final int holder;
    private final int heldPoint;

    WingSkeleton(BakedModel model, String file) {
        this.model = model;
        wings = Arrays.stream(WingStyle.values()).anyMatch(style -> file.equals(style.model()));
        // The glass ones move on the arms of the pairs they are made from.
        String arm = file.startsWith(GLASS_BLADES) ? "mecha_blade" : file.startsWith(GLASS_MECHA) ? "mecha" : file;
        fit = FITS.getOrDefault(arm, STIFF);
        BakedJoints joints = model.joints;
        int bones = joints.parent.length;
        int[] hanging = new int[bones];
        for (int i = bones - 1; i >= 0; i--) {
            int bone = joints.order[i];
            if (joints.parent[bone] >= 0) {
                hanging[joints.parent[bone]] += hanging[bone] + 1;
            }
        }
        upperArm = most(hanging, -1);
        elbow = most(hanging, upperArm);
        float[] reach = new float[bones];
        for (int i = 0; i < model.weight.length; i++) {
            if (model.weight[i] > 0.5f) {
                int bone = model.bone[i] & 0xFF;
                reach[bone] = Math.max(reach[bone], Math.abs(model.rest[i / 4 * 3]));
            }
        }
        beam = new float[model.head.points];
        heldPoint = beams();
        onWing = new boolean[bones];
        for (int bone : joints.order) {
            int parent = joints.parent[bone];
            onWing[bone] = fit.floats || swings(bone) && (parent >= 0 && onWing[parent] || hanging[bone] > 0 || reach[bone] >= MOUNT);
        }
        for (int i = 0; i < beam.length; i++) {
            if (beam[i] > 0) {
                onWing[model.bone[i * 4] & 0xFF] = false;
            }
        }
        still = new boolean[bones];
        for (int bone = 0; bone < bones; bone++) {
            still[bone] = wings && !onWing[bone] && firm(bone);
        }
        holder = heldPoint < 0 ? -1 : holder(heldPoint);
        findShoulder();
    }

    /** Whether the file ever turns a bone. A plate on the back stays as it is, even if a gear hangs on it. */
    private boolean swings(int bone) {
        int values = BakedModel.BONE_VALUES;
        int idle = bone * BakedModel.STATES * values;
        for (int state = 1; state < BakedModel.STATES; state++) {
            float same = 0;
            for (int i = 0; i < 4; i++) {
                same += model.still[idle + i] * model.still[idle + state * values + i];
            }
            if (Math.abs(same) < SAME_TURN) {
                return true;
            }
        }
        return false;
    }

    /** Whether a bone of the mount keeps its size, near the back; flames and crystals of the mount do not. */
    private boolean firm(int bone) {
        int values = BakedModel.BONE_VALUES;
        int idle = bone * BakedModel.STATES * values;
        for (State state : new State[] {State.WALK, State.SPRINT, State.SNEAK}) {
            if (Math.abs(model.still[idle + state.ordinal() * values + 7] - model.still[idle + 7]) > SAME_SIZE) {
                return false;
            }
        }
        for (int i = 0; i < beam.length; i++) {
            if ((model.bone[i * 4] & 0xFF) == bone && model.rest[i * 3 + 2] > ABOVE_BACK) {
                return false;
            }
        }
        return true;
    }

    /** Whether it is held by the back and so stays as it is while standing, whatever the wings do. */
    boolean still(int bone) {
        return still[bone];
    }

    /** The joint is where the wing touches the mount, or the back if it has none, so no gap opens however it turns. */
    private void findShoulder() {
        float[] away = new float[beam.length];
        float least = Float.MAX_VALUE;
        for (int i = 0; i < beam.length; i++) {
            away[i] = turns(i) ? toMount(i) : Float.MAX_VALUE;
            least = Math.min(least, away[i]);
        }
        if (least > MOUNT) {
            shoulder.set(SHOULDER);
            return;
        }
        contact = new int[beam.length];
        int count = 0;
        for (int i = 0; i < beam.length; i++) {
            if (away[i] < least + CONTACT) {
                shoulder.add(model.rest[i * 3], model.rest[i * 3 + 1], model.rest[i * 3 + 2]);
                contact[count++] = i;
            }
        }
        contact = Arrays.copyOf(contact, count);
        shoulder.div(count);
    }

    /** Whether a point of the right side belongs to the wing and lies near the back. */
    private boolean turns(int point) {
        float x = model.rest[point * 3];
        float z = model.rest[point * 3 + 2];
        return onWing[model.bone[point * 4] & 0xFF] && x > 0 && x < 2 * MOUNT && z > 13 && z < 25;
    }

    private float toMount(int point) {
        float x = model.rest[point * 3];
        float y = model.rest[point * 3 + 1];
        float z = model.rest[point * 3 + 2];
        float least = Float.MAX_VALUE;
        for (int i = 0; i < beam.length; i++) {
            if (beam[i] == 0 && !onWing[model.bone[i * 4] & 0xFF]) {
                least = Math.min(least, Vector3f.distance(x, y, z, model.rest[i * 3], model.rest[i * 3 + 1], model.rest[i * 3 + 2]));
            }
        }
        return least < Float.MAX_VALUE ? least
                : (float) Math.hypot(Math.max(0, x - MOUNT), Math.max(0, -2 - y));
    }

    /** The bone with the most others on it; {@code on} = -1 for one that hangs on nothing. */
    private int most(int[] hanging, int on) {
        int most = -1;
        for (int bone = 0; bone < hanging.length; bone++) {
            if (model.joints.parent[bone] == on && (most < 0 || hanging[bone] > hanging[most])) {
                most = bone;
            }
        }
        return most;
    }

    /** Finds the beams and returns the point where they end at the wing, -1 for none. */
    private int beams() {
        int farthest = -1;
        for (BakedModel.Layer layer : model.head.layers) {
            if (fit.fold && "ribbon".equals(layer.face)) {
                for (char point : layer.corners) {
                    beam[point] = 1;
                    farthest = farthest < 0 || model.rest[point * 3] > model.rest[farthest * 3] ? point : farthest;
                }
            }
        }
        for (int i = 0; farthest >= 0 && i < beam.length; i++) {
            beam[i] *= Math.clamp(model.rest[i * 3] / model.rest[farthest * 3], 0, 1);
        }
        return farthest;
    }

    /** The bone of the wing that has a point next to the given one. */
    private int holder(int point) {
        int best = -1;
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < beam.length; i++) {
            int bone = model.bone[i * 4] & 0xFF;
            if (onWing[bone] && model.weight[i * 4] > 0.99f) {
                float far = Vector3f.distanceSquared(model.rest[i * 3], model.rest[i * 3 + 1], model.rest[i * 3 + 2],
                        model.rest[point * 3], model.rest[point * 3 + 1], model.rest[point * 3 + 2]);
                if (far < nearest) {
                    nearest = far;
                    best = bone;
                }
            }
        }
        return best;
    }

    /** Whether it has a wing at all; other cosmetics lie in the same kind of file. */
    boolean shoulders() {
        return contact.length > 0 && wings;
    }

    /** See {@link Fit}. */
    boolean plain() {
        return fit.plain;
    }

    boolean folds() {
        return fit.fold;
    }

    /** Whether a bone lies beyond the elbow's bone, so that it trails. */
    boolean onHand(int bone) {
        int on = model.joints.parent[bone];
        return on >= 0 && bone != upperArm && bone != elbow && onWing[bone];
    }

    /** Whether it turns with the wing; the others are the mount. */
    boolean onWing(int bone) {
        return onWing[bone];
    }

    /**
     * Holds the shoulder where it is. The file's poses push the whole wing back while the arms swing, which would pull it
     * off its mount or stretch what holds it; here it folds back around the shoulder instead.
     */
    void pin(float[] m, float swing, Matrix4f turn) {
        if (contact.length == 0) {
            return;
        }
        float x = 0;
        float y = 0;
        float z = 0;
        for (int point : contact) {
            float rx = model.rest[point * 3];
            float ry = model.rest[point * 3 + 1];
            float rz = model.rest[point * 3 + 2];
            for (int k = point * 4; k < point * 4 + 4; k++) {
                float weight = model.weight[k];
                int b = (model.bone[k] & 0xFF) * MATRIX;
                x += weight * (m[b] * rx + m[b + 1] * ry + m[b + 2] * rz + m[b + 3]);
                y += weight * (m[b + 4] * rx + m[b + 5] * ry + m[b + 6] * rz + m[b + 7]);
                z += weight * (m[b + 8] * rx + m[b + 9] * ry + m[b + 10] * rz + m[b + 11]);
            }
        }
        x = x / contact.length - shoulder.x;
        y = y / contact.length - shoulder.y;
        z = z / contact.length - shoulder.z;
        turn.translation(shoulder)
                .rotateZ((float) -Math.toRadians(fit.tuck * swing))
                .rotateY((float) -Math.toRadians(fit.lift * swing))
                .translate(-shoulder.x - x, -shoulder.y - y, -shoulder.z - z);
        for (int bone = 0; bone < onWing.length; bone++) {
            if (onWing[bone]) {
                apply(turn, m, bone * MATRIX);
            }
        }
    }

    /** Turns the posed bones around the shoulder. The matrices are three rows of four, one after the other. */
    void stroke(float[] bones, WingStroke stroke, Matrix4f turn) {
        stroke.wing(turn, shoulder, fit.back, fit.slant, 0);
        for (int bone = 0; bone < onWing.length; bone++) {
            if (onWing[bone]) {
                apply(turn, bones, bone * MATRIX);
            }
        }
    }

    /** Lets the beams end where the wing holds them. */
    void pullBeams(float[] m, float[] points, Vector3f scratch) {
        if (holder < 0) {
            return;
        }
        float x = model.rest[heldPoint * 3];
        float y = model.rest[heldPoint * 3 + 1];
        float z = model.rest[heldPoint * 3 + 2];
        int b = holder * MATRIX;
        scratch.set(m[b] * x + m[b + 1] * y + m[b + 2] * z + m[b + 3],
                m[b + 4] * x + m[b + 5] * y + m[b + 6] * z + m[b + 7],
                m[b + 8] * x + m[b + 9] * y + m[b + 10] * z + m[b + 11]);
        scratch.sub(points[heldPoint * 3], points[heldPoint * 3 + 1], points[heldPoint * 3 + 2]);
        for (int i = 0; i < beam.length; i++) {
            if (beam[i] > 0) {
                points[i * 3] += beam[i] * scratch.x;
                points[i * 3 + 1] += beam[i] * scratch.y;
                points[i * 3 + 2] += beam[i] * scratch.z;
            }
        }
    }

    private static void apply(Matrix4f t, float[] m, int at) {
        for (int column = 0; column < 4; column++) {
            float x = m[at + column];
            float y = m[at + 4 + column];
            float z = m[at + 8 + column];
            float one = column == 3 ? 1 : 0;
            m[at + column] = t.m00() * x + t.m10() * y + t.m20() * z + t.m30() * one;
            m[at + 4 + column] = t.m01() * x + t.m11() * y + t.m21() * z + t.m31() * one;
            m[at + 8 + column] = t.m02() * x + t.m12() * y + t.m22() * z + t.m32() * one;
        }
    }
}
