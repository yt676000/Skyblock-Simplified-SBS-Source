/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import com.google.gson.Gson;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.SkyblockSimplifiedSBS;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Shape of one pair of painted feather wings, written by {@code scripts/cosmetics/make_wings.py}. Only
 * the right wing is stored, the left one is its mirror image. Units and axes are those of {@link WingMesh}.
 */
final class FeatherWings {

    /**
     * One feather, or whatever else is fixed to the wing's arm.
     *
     * @param s     where on the arm it is jointed, 0 = shoulder, 1 = wrist
     * @param off   shift from that joint
     * @param angle above the horizon while the wing is fully spread, in degrees
     * @param glow  lit by itself instead of by the world
     * @param tip   length of a feather that sheds particles, 0 for the others
     * @param bone  shrinks with the arm when the wing folds
     * @param tint  takes the chosen colours; metal does not
     * @param quads each 4 corners of x, y, z, u, v
     */
    record Piece(float s, float[] off, float angle, float yaw, boolean glow, float tip, boolean bone, boolean tint,
                 float[][] quads) {}

    /** A hanging chain: {@code links} times {@code link}, {@code step} apart, then the charm, if any. */
    record Chain(float s, float[] off, int links, float step, float turn, float[] link, float[] charm) {}

    /** Shoulder joint, so that the foremost feathers touch a back without cape or armour. */
    private static final float ROOT_X = 1.6f;
    private static final float ROOT_Y = -3;
    private static final float ROOT_Z = 20.6f;
    private static final Vector3f SHOULDER = new Vector3f(ROOT_X, ROOT_Y, ROOT_Z);
    /** Degrees the wing folds back while it is slanted, and its share of the slant, see {@link WingStroke#wing}. */
    private static final float SLANT_BACK = 30;
    private static final float SLANT = 0.75f;
    /** Degrees the wing folds back further than others while the arms swing: feathers hang lower than blades. */
    private static final float FOLD_BACK = 27;
    /** Degrees above the horizon to which the feathers near the shoulder then rise, behind the wearer. */
    private static final float LEVEL = 5;
    /** Direction all feathers close up to when the wing folds. */
    private static final float FOLD_ANGLE = -22;
    private static final float[] ARM_X = {0, 4.5f, 9.2f, 12.6f};
    private static final float[] ARM_Z = {0, 3.6f, 7.2f, 8.6f};

    final List<Piece> pieces;
    final List<Chain> chains;
    /** The pieces that shed particles. */
    final List<Piece> tips = new ArrayList<>();

    private record Document(List<Piece> pieces, List<Chain> chains) {}

    private FeatherWings(Document document) {
        pieces = List.copyOf(document.pieces);
        chains = List.copyOf(document.chains);
        for (Piece piece : pieces) {
            if (piece.tip > 0) {
                tips.add(piece);
            }
        }
    }

    static FeatherWings load(String file) {
        String path = "/assets/" + SkyblockSimplifiedSBS.MOD_ID + "/wings/" + file + ".json";
        try (Reader reader = new InputStreamReader(
                Objects.requireNonNull(FeatherWings.class.getResourceAsStream(path), path), StandardCharsets.UTF_8)) {
            return new FeatherWings(new Gson().fromJson(reader, Document.class));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Moves {@code matrix} from the wearer's space to that of a wing's shoulder; -1 is the left side. */
    static Matrix4f shoulder(Matrix4f matrix, int side) {
        return matrix.scale(side, 1, 1).translate(ROOT_X, ROOT_Y, ROOT_Z);
    }

    /** Sets {@code out} to the same, with the wing turned by the stroke of a flight. */
    static Matrix4f shoulder(Matrix4f out, int side, WingAnimator animator) {
        return shoulder(animator.stroke.wing(out, SHOULDER, SLANT_BACK, SLANT, 0, side), side);
    }

    /** Moves {@code matrix} from the shoulder to a joint on the arm, in the wing's current pose. */
    static Matrix4f joint(Matrix4f matrix, float s, float[] off, WingAnimator animator,
                          WingSettings settings) {
        float at = Math.clamp(s, 0, 1) * (ARM_X.length - 1);
        int from = Math.min((int) at, ARM_X.length - 2);
        float mix = at - from;
        float scale = armScale(animator);
        float x = (ARM_X[from] + (ARM_X[from + 1] - ARM_X[from]) * mix) * scale;
        float z = (ARM_Z[from] + (ARM_Z[from + 1] - ARM_Z[from]) * mix) * scale;
        return matrix.rotateZ(radians(animator.sweepAt(s, settings) - FOLD_BACK * animator.tucked()))
                .rotateY(-radians(animator.flapAt(s, settings)))
                .translate(x + off[0], off[1], z + off[2]);
    }

    /** Moves {@code matrix} from the shoulder into the piece's own space. */
    static Matrix4f place(Matrix4f matrix, Piece piece, WingAnimator animator, WingSettings settings) {
        joint(matrix, piece.s, piece.off, animator, settings).rotateZ(radians(piece.yaw))
                .rotateY(-radians(angle(piece, animator)));
        return piece.bone ? matrix.scale(armScale(animator)) : matrix;
    }

    /** Of a feather above the horizon. Those that hang near the shoulder rise behind the wearer while the arms swing. */
    private static float angle(Piece piece, WingAnimator animator) {
        float angle = FOLD_ANGLE + (piece.angle - FOLD_ANGLE) * animator.fan();
        float hangs = piece.bone ? 0 : Math.clamp((0.8f - piece.s) / 0.3f, 0, 1) * animator.tucked();
        return angle + Math.max(0, LEVEL - angle) * hangs;
    }

    private static float armScale(WingAnimator animator) {
        return 0.62f + 0.38f * animator.fan();
    }

    private static float radians(float degrees) {
        return (float) Math.toRadians(degrees);
    }
}
