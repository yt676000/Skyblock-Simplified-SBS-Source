/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.Arrays;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * Where the bones of a {@link BakedModel} hang on each other. The file only says where every bone lies in every pose.
 * Mixing two poses mixes turns and places apart, so a gear would leave its axle and an arm its elbow on the way from one
 * to the other. This finds the point every bone turns around: one it shares with another bone in all poses, else the one
 * that moves least. {@link BakedRig} mixes the place of that point, or takes it from the other bone.
 */
final class BakedJoints {

    /** A bone whose calmest point moves less than this, in pixels, is held by the wearer's body. */
    private static final double HELD = 0.3;
    /** Two bones share a point if it stays together this well, in pixels. */
    private static final double SHARED = 0.05;
    /** Pulls the joint slightly to the bone's middle, for a bone that hardly turns. */
    private static final double PULL = 1e-4;
    private static final int VALUES = 12;

    /** x y z at rest, for every bone. */
    final float[] at;
    /** The bone it hangs on, -1 for none. */
    final int[] parent;
    /** All bones, each after the one it hangs on. */
    final int[] order;
    private final int bones;
    private final int frames;
    /** For every bone and pose the turn with its size, three rows of three, then the place. */
    private double[] lies;
    private double[] middle;
    private final double[] still = new double[VALUES];
    private final double[] found = new double[3];

    BakedJoints(int bones, float[] poses, float[] rest, byte[] bone, float[] weight) {
        this.bones = bones;
        frames = poses.length / BakedModel.BONE_VALUES / bones;
        at = new float[bones * 3];
        parent = new int[bones];
        order = new int[bones];
        lies = lies(poses);
        middle = middles(rest, bone, weight);
        link();
    }

    private double[] lies(float[] poses) {
        double[] out = new double[bones * frames * VALUES];
        for (int i = 0; i < bones * frames; i++) {
            int from = i * BakedModel.BONE_VALUES;
            Quaternionf way = new Quaternionf(poses[from + 1], poses[from + 2], poses[from + 3], poses[from]).normalize();
            Matrix3f turn = new Matrix3f().rotation(way);
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 3; column++) {
                    out[i * VALUES + row * 3 + column] = turn.get(column, row) * poses[from + 7];
                }
                out[i * VALUES + 9 + row] = poses[from + 4 + row];
            }
        }
        return out;
    }

    /** The middle of the points that hang on each bone. */
    private double[] middles(float[] rest, byte[] bone, float[] weight) {
        double[] sum = new double[bones * 3];
        double[] total = new double[bones];
        for (int i = 0; i < weight.length; i++) {
            int index = bone[i] & 0xFF;
            total[index] += weight[i];
            for (int k = 0; k < 3; k++) {
                sum[index * 3 + k] += weight[i] * rest[i / 4 * 3 + k];
            }
        }
        for (int i = 0; i < sum.length; i++) {
            sum[i] /= Math.max(total[i / 3], 1e-9);
        }
        return sum;
    }

    /** Always takes the bone that fits best to one already taken, else the calmest one. */
    private void link() {
        double[] calm = new double[bones];
        double[] best = new double[bones];
        int[] with = new int[bones];
        double[] shared = new double[bones * 3];
        boolean[] taken = new boolean[bones];
        Arrays.fill(best, Double.MAX_VALUE);
        for (int bone = 0; bone < bones; bone++) {
            calm[bone] = solve(bone, -1);
            for (int k = 0; k < 3; k++) {
                at[bone * 3 + k] = (float) found[k];
            }
        }
        for (int step = 0; step < bones; step++) {
            int next = least(best, taken);
            boolean hangs = best[next] < SHARED * SHARED;
            if (!hangs) {
                next = least(calm, taken);
            }
            parent[next] = hangs ? with[next] : -1;
            for (int k = 0; hangs && k < 3; k++) {
                at[next * 3 + k] = (float) shared[next * 3 + k];
            }
            taken[next] = true;
            order[step] = next;
            for (int bone = 0; bone < bones; bone++) {
                if (taken[bone] || calm[bone] < HELD * HELD) {
                    continue;
                }
                double apart = solve(bone, next);
                if (apart < best[bone]) {
                    best[bone] = apart;
                    with[bone] = next;
                    System.arraycopy(found, 0, shared, bone * 3, 3);
                }
            }
        }
    }

    private static int least(double[] values, boolean[] taken) {
        int least = -1;
        for (int i = 0; i < values.length; i++) {
            if (!taken[i] && (least < 0 || values[i] < values[least])) {
                least = i;
            }
        }
        return least;
    }

    /**
     * Finds the point of a bone that moves least against another bone, or against the wearer for -1.
     *
     * @return the square of how far it still moves at most
     */
    private double solve(int bone, int against) {
        int own = bone * frames * VALUES;
        int other = against * frames * VALUES;
        if (against < 0) {
            Arrays.fill(still, 0);
            for (int i = 0; i < frames * VALUES; i++) {
                still[i % VALUES] += lies[own + i] / frames;
            }
        }
        // Least squares over all poses, for the difference of the two turns and places.
        double xx = PULL;
        double xy = 0;
        double xz = 0;
        double yy = PULL;
        double yz = 0;
        double zz = PULL;
        double x = PULL * middle[bone * 3];
        double y = PULL * middle[bone * 3 + 1];
        double z = PULL * middle[bone * 3 + 2];
        for (int frame = 0; frame < frames; frame++) {
            for (int row = 0; row < 3; row++) {
                double a = apart(own, other, against, frame, row * 3);
                double b = apart(own, other, against, frame, row * 3 + 1);
                double c = apart(own, other, against, frame, row * 3 + 2);
                double d = apart(own, other, against, frame, 9 + row);
                xx += a * a / frames;
                xy += a * b / frames;
                xz += a * c / frames;
                yy += b * b / frames;
                yz += b * c / frames;
                zz += c * c / frames;
                x -= a * d / frames;
                y -= b * d / frames;
                z -= c * d / frames;
            }
        }
        // Cramer's rule; PULL keeps the determinant away from zero.
        double p = yy * zz - yz * yz;
        double q = xz * yz - xy * zz;
        double r = xy * yz - xz * yy;
        double s = xy * xz - xx * yz;
        double size = xx * p + xy * q + xz * r;
        found[0] = (p * x + q * y + r * z) / size;
        found[1] = (q * x + (xx * zz - xz * xz) * y + s * z) / size;
        found[2] = (r * x + s * y + (xx * yy - xy * xy) * z) / size;
        double most = 0;
        for (int frame = 0; frame < frames; frame++) {
            double far = 0;
            for (int row = 0; row < 3; row++) {
                double left = apart(own, other, against, frame, 9 + row);
                for (int k = 0; k < 3; k++) {
                    left += apart(own, other, against, frame, row * 3 + k) * found[k];
                }
                far += left * left;
            }
            most = Math.max(most, far);
        }
        return most;
    }

    private double apart(int own, int other, int against, int frame, int value) {
        int index = frame * VALUES + value;
        return lies[own + index] - (against < 0 ? still[value] : lies[other + index]);
    }

    /** From here on the poses give the place of the joint instead of the place of the wearer's feet. */
    void moveInto(float[] poses) {
        for (int i = 0; i < bones * frames; i++) {
            int joint = i / frames * 3;
            for (int row = 0; row < 3; row++) {
                double moved = 0;
                for (int k = 0; k < 3; k++) {
                    moved += lies[i * VALUES + row * 3 + k] * at[joint + k];
                }
                poses[i * BakedModel.BONE_VALUES + 4 + row] += (float) moved;
            }
        }
        // Only needed while loading.
        lies = null;
        middle = null;
    }
}
