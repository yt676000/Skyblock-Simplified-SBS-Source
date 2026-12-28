/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The rowing beat for wings with joints. Most of it is the shoulder blade: in flight the wing stands slanted, its upper
 * edge at the back and the lower one behind it. The beat itself is small: the stretched wing pulls forward and down; on
 * the way back it folds a little at elbow and wrist and rises.
 *
 * <p>It only gives angles. Every part turns around its joint and keeps its shape. Each joint is a {@link Hinge} that
 * follows the one before it, so the outer parts trail. Angles are for the right wing, in radians; axes as everywhere:
 * x sideways, y to the front, z up.
 */
final class WingStroke {

    /** Parts that beat one after the other; a wing with an arm is one, the cyber wings' blades are four. */
    static final int STRANDS = 4;
    /** Share of a beat between two of them. */
    private static final float STRAND_LAG = 0.025f;

    /** After a drawing by the maintainer, who may want another angle. */
    private static final float SLANT = (float) Math.toRadians(45);
    /** How far the shoulder blade goes along with the beat, to both sides of that. */
    private static final float SLANT_SWING = (float) Math.toRadians(5);
    /** The shoulder: to the front, up, and the upper arm around itself; at the top of the beat and at the bottom. */
    private static final float BACK = (float) Math.toRadians(-6);
    private static final float FORWARD = (float) Math.toRadians(12);
    private static final float RAISE = (float) Math.toRadians(9);
    private static final float LOWER = (float) Math.toRadians(-9);
    private static final float TWIST = (float) Math.toRadians(8);
    /** A paddle turns around its own length: nearly upright at the top, flat while it pushes, see {@link FlightBeat#faced}. */
    private static final float PADDLE_EDGE = (float) Math.toRadians(3);
    private static final float PADDLE_FACE = (float) Math.toRadians(85);
    /** Share of the paddle's turn in a jump, whose beats are short: more would turn faster than the wing itself. */
    private static final float JUMP_PADDLE = 0.6f;
    /** Share of the full slant in a jump, which is too short for more. */
    private static final float JUMP_SLANT = 0.6f;
    /** Share of the folded pose at the middle of the way back. */
    private static final float FOLD = 0.28f;

    /** From the back to the tips every joint is a little slower. */
    private static final float BLADE_STIFFNESS = 26;
    private static final float SHOULDER_STIFFNESS = 22;
    private static final float ELBOW_STIFFNESS = 18;
    /** Quick enough to be flat in time. */
    private static final float PADDLE_STIFFNESS = 40;
    /** Even a calm beat pushes with the whole face. */
    private static final float FULL_FACE = 0.85f;
    private static final float WRIST_STIFFNESS = 13;

    private final Hinge[] slant = hinges(BLADE_STIFFNESS);
    private final Hinge[] forward = hinges(SHOULDER_STIFFNESS);
    private final Hinge[] lift = hinges(SHOULDER_STIFFNESS);
    private final Hinge[] twist = hinges(SHOULDER_STIFFNESS);
    private final Hinge[] elbow = hinges(ELBOW_STIFFNESS);
    private final Hinge[] wrist = hinges(WRIST_STIFFNESS);
    private final Hinge[] paddle = hinges(PADDLE_STIFFNESS);
    private float rest;
    private float lastPhase;
    private float lastAmount;
    /** 0..1, how far a jump takes the stroke's pose, and how far its beat pushes. */
    private float hop;
    private float push;

    private static Hinge[] hinges(float stiffness) {
        Hinge[] out = new Hinge[STRANDS];
        for (int i = 0; i < STRANDS; i++) {
            out[i] = new Hinge(stiffness);
        }
        return out;
    }

    /** Follows the beats, which have already moved on by {@code dt} seconds. {@code rows}: whether a jump rows too. */
    void update(FlightBeat flight, JumpBeat jump, boolean rows, float dt) {
        hop = rows ? jump.air() : 0;
        push = rows ? jump.push() : 0;
        float phase = flight.phase();
        float amount = flight.row();
        float way = phase - lastPhase;
        way -= (float) Math.floor(way);
        rest += dt;
        int steps = (int) (rest / Hinge.STEP);
        rest -= steps * Hinge.STEP;
        for (int i = 1; i <= steps; i++) {
            // Where the beat was at this step, seen back from now.
            float ago = dt <= 0 ? 0 : Math.min(1, (rest + (steps - i) * Hinge.STEP) / dt);
            step(flight, ago * way, amount + (lastAmount - amount) * ago);
        }
        lastPhase = phase;
        lastAmount = amount;
    }

    private void step(FlightBeat flight, float ago, float amount) {
        for (int i = 0; i < STRANDS; i++) {
            float lag = ago + i * STRAND_LAG;
            float down = flight.lowered(lag);
            float up = flight.gathered(lag);
            slant[i].step(amount * (SLANT + SLANT_SWING * (2 * down - 1)) + (1 - amount) * hop * JUMP_SLANT * SLANT);
            forward[i].step(amount * (BACK + (FORWARD - BACK) * down) + (1 - amount) * push * FORWARD);
            lift[i].step(amount * (RAISE + (LOWER - RAISE) * down));
            twist[i].step(amount * TWIST * down);
            elbow[i].step(amount * up);
            paddle[i].step(Math.min(1, amount / FULL_FACE) * (PADDLE_EDGE + (PADDLE_FACE - PADDLE_EDGE) * flight.faced(lag))
                    + (1 - amount) * hop * (PADDLE_EDGE + JUMP_PADDLE * (PADDLE_FACE - PADDLE_EDGE) * Math.min(1, push)));
            wrist[i].step(amount * up);
        }
    }

    boolean active() {
        return Math.abs(slant[0].value()) > 0.001f;
    }

    /** 0..1, how far the wings stand slanted, which folds them back already. */
    float slanted() {
        return Math.clamp(slant[0].value() / SLANT, 0, 1);
    }

    /** Share of the folded pose that the elbow takes up. */
    float elbowFold() {
        return FOLD * elbow[0].value();
    }

    /** The same for the hand, which follows. */
    float wristFold() {
        return FOLD * wrist[0].value();
    }

    /** Radians a blade is turned around its own length at its last hinge, its lower edge to the back. */
    float paddle(int strand) {
        return paddle[strand].value();
    }

    /** 0..1, how far hinge 1 or 2 of a strand is drawn in on the way back. */
    float gathered(int strand, int hinge) {
        return (hinge == 1 ? elbow : wrist)[strand].value();
    }

    /**
     * Turns the right wing at its shoulder blade and its shoulder, all of it alike.
     *
     * @param out      replaced by the way from where the wing would be without the stroke
     * @param shoulder where it is jointed: this point stays where it is
     * @param back     degrees it folds back while it is slanted, out of the way of head and arms
     * @param share    of the full slant
     */
    Matrix4f wing(Matrix4f out, Vector3f shoulder, float back, float share, int strand) {
        if (!active()) {
            return out.identity();
        }
        float away = (float) Math.toRadians(back) * Math.min(1, slant[strand].value() / SLANT);
        return out.translation(shoulder)
                .rotateZ(forward[strand].value() - away)
                .rotateX(-share * slant[strand].value())
                .rotateY(-lift[strand].value())
                .rotateX(-twist[strand].value())
                .translate(-shoulder.x, -shoulder.y, -shoulder.z);
    }

    /** The same for either wing; the left one ({@code side} -1) is the mirror image. */
    Matrix4f wing(Matrix4f out, Vector3f shoulder, float back, float share, int strand, int side) {
        return wing(out, shoulder, back, share, strand).scaleLocal(side, 1, 1).scale(side, 1, 1);
    }

    /** Moves x, y, z of the first {@code length} values. */
    static void move(Matrix4f turn, float[] points, int length, Vector3f scratch) {
        for (int i = 0; i < length; i += 3) {
            turn.transformPosition(points[i], points[i + 1], points[i + 2], scratch);
            points[i] = scratch.x;
            points[i + 1] = scratch.y;
            points[i + 2] = scratch.z;
        }
    }
}
