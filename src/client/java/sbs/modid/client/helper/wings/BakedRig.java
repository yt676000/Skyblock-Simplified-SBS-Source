/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.client.helper.wings.BakedModel.Loop;
import sbs.modid.client.helper.wings.BakedModel.State;

/**
 * Moves one {@link BakedModel} on one wearer: mixes the poses of its states, runs its loops and leaves every point where
 * it is in this frame. Keep one per wearer and cosmetic. Render thread only.
 *
 * <p>States only change weights that are eased, and the beat is integrated, so nothing ever jumps.
 */
final class BakedRig {

    /**
     * What a player can set, already in range.
     *
     * @param fallSpeed  of the pose and the beat while falling, 1 is the speed of every other pose
     * @param jumpSpeed  of everything else a jump sets off: the beat, the rise, the landing and the way back
     * @param backAngle  degrees, 25 as designed
     * @param sprintFold degrees, 15 as designed
     * @param rowing     see {@link WingSettings#rowingFlight}
     * @param stopSpeed  of the way back to rest after a sprint or a flight, 1 is the speed of every other pose
     * @param engineBack see {@link WingSettings#engineBackInSprint}
     */
    record Tuning(boolean idle, boolean walk, boolean sprint, boolean sneak, boolean jump, float speed, float strength,
                  float fallSpeed, float jumpSpeed, float backAngle, float sprintFold, boolean rowing, float stopSpeed,
                  boolean engineBack) {
        Tuning(boolean idle, boolean walk, boolean sprint, boolean sneak, boolean jump, float speed, float strength,
               float fallSpeed, float jumpSpeed, float backAngle, float sprintFold, boolean rowing) {
            this(idle, walk, sprint, sneak, jump, speed, strength, fallSpeed, jumpSpeed, backAngle, sprintFold, rowing, 1, false);
        }

        Tuning(boolean idle, boolean walk, boolean sprint, boolean sneak, boolean jump, float speed, float strength,
               float fallSpeed, float jumpSpeed, float backAngle, float sprintFold) {
            this(idle, walk, sprint, sneak, jump, speed, strength, fallSpeed, jumpSpeed, backAngle, sprintFold, false);
        }

        static final Tuning DESIGNED = new Tuning(true, true, true, true, true, 1, 1, 0.4f, 1, 25, 15);
    }

    private static final float TAU = (float) (Math.PI * 2);
    /** How fast a pose is taken up, per second. */
    private static final float EASE = 9;
    private static final float MAX_STEP = 0.1f;
    /** {@link JumpBeat#push} where the pose in the file was taken. */
    private static final float BEAT_PEAK = 0.81f;
    /** The walk speed the file's walking pose was made for. */
    private static final float WALK = 0.86f;
    /** The degrees the file's BACK pose lies behind IDLE. */
    private static final float BACK_STEP = 20;
    /** Beats per second as wings have them. */
    private static final float[] RATES = {1 / 3f, 1 / 3f + WALK, 2.67f, 1 / 3f, 1 / 3f, 1.3f, 0, 0};

    // Scratch objects, render thread only.
    private static final Vector3f POINT = new Vector3f();
    private static final Matrix4f TURN = new Matrix4f();

    final BakedModel model;
    /** Where every point is now, x y z. */
    final float[] points;
    /** 0..1 per state, together 1, without BEAT and BACK. */
    final float[] states = new float[BakedModel.STATES];
    private final float[] target = new float[BakedModel.STATES];
    private final float[] mix = new float[BakedModel.STATES];
    private final float[] beating = new float[BakedModel.STATES];
    /** Three rows of four for every bone. */
    final float[] bones;
    private final float[] loops;
    private final double[] loopTurns;
    /** How much more of the folded pose the hand has than the arm. */
    private float trail;
    private float phase;
    private float rate;
    private final JumpBeat jump = new JumpBeat();
    private final WingStop stop = new WingStop();
    private final FlightBeat flight = new FlightBeat();
    private final WingStroke stroke = new WingStroke();
    /** Whether it is a pair of wings with a shoulder. */
    private final boolean pinned;
    /** {@code null} without an engine. */
    final JetFlame jet;
    /** {@code null} without one. */
    final SteamEngine engine;
    /** Seconds since it was put on; wraps after a day, where no loop shows it. */
    double time;

    BakedRig(BakedModel model) {
        this.model = model;
        jet = JetFlame.of(model, model.file);
        engine = model.head.engine == null ? null : new SteamEngine(model.head.engine);
        pinned = model.skeleton != null && model.skeleton.shoulders();
        points = new float[model.rest.length];
        bones = new float[model.head.bones * 12];
        loops = new float[model.head.loops.length * 12];
        loopTurns = new double[model.head.loops.length];
        states[State.IDLE.ordinal()] = 1;
        rate = rates()[0];
    }

    private float[] rates() {
        return model.head.rates == null ? RATES : model.head.rates;
    }

    float phase() {
        return phase;
    }

    void update(WingAnimator.Input in, Tuning tuning, float seconds) {
        float dt = Math.clamp(seconds, 0, MAX_STEP);
        float ease = 1 - (float) Math.exp(-EASE * dt);
        jump.update(in, tuning.jump(), tuning.jumpSpeed(), dt);
        stop.update(in, dt);
        if (stop.active()) {
            ease = 1 - (float) Math.exp(-EASE * tuning.stopSpeed() * dt);
        }
        aim(in, tuning);
        float calm = 1;
        if (in.flying()) {
            calm = 1;
        } else if (stop.active()) {
            calm = tuning.stopSpeed();
        } else if (target[State.FALL.ordinal()] > 0) {
            calm = tuning.fallSpeed();
        } else if (target[State.RISE.ordinal()] > 0 || tuning.jump() && jump.settling() && !in.sneaking()) {
            calm = tuning.jumpSpeed();
        }
        // Folding out of the arms' way never waits.
        calm += (1 - calm) * (in.onGround() && !(tuning.jump() && jump.touching()) ? Math.clamp(in.walkSpeed() / WALK, 0, 1) : 0);
        float take = 1 - (float) Math.exp(-EASE * calm * dt);
        float toRate = 0;
        for (int i = 0; i < states.length; i++) {
            states[i] += (target[i] - states[i]) * take;
            toRate += target[i] * rates()[i] * (i == State.FALL.ordinal() && !in.flying() ? tuning.fallSpeed() : 1);
        }
        flight.rest(in.rests(tuning.idle(), tuning.walk(), tuning.sprint()), dt);
        rate += (toRate - rate) * ease;
        phase = wrap(phase + dt * rate * tuning.speed());
        flight.update(in, tuning.speed(), Math.min(tuning.strength(), 1), tuning.rowing(), tuning.stopSpeed(), dt);
        stroke.update(flight, jump, tuning.rowing(), dt);
        if (jet != null) {
            // The one tick on the ground between two jumps is no sprint on the ground, or the engine would swing in each of them.
            jet.update(in, jump.push(), tuning.engineBack() && !jump.touching(), dt);
        }
        if (engine != null) {
            engine.update(in, in.flying() ? flight.phase() : phase, in.flying() ? flight.beating() : tuning.strength(), dt);
        }
        boolean strokes = model.skeleton != null && stroke.active();
        time = (time + dt) % 86400;

        float push = jump.push() / BEAT_PEAK * tuning.strength();
        // The beat was made for spread wings; folded ones would be torn apart by it.
        push *= 1 - states[State.SNEAK.ordinal()];
        float back = (tuning.backAngle() - 25) / BACK_STEP
                + states[State.SPRINT.ordinal()] * (tuning.sprintFold() - 15) / BACK_STEP;
        // The more a state already folds, the less room is left behind the back.
        back *= 1 - 0.7f * states[State.SPRINT.ordinal()] - 0.5f * states[State.WALK.ordinal()] - 0.5f * states[State.SNEAK.ordinal()];
        System.arraycopy(states, 0, mix, 0, mix.length);
        // In flight the wings go from the raised pose to the bottom of a beat and back. Both are poses of the file, and
        // the shares stay between 0 and 1, so no joint is pushed further than it was designed to go.
        float down = flight.down(0) * states[State.FALL.ordinal()];
        mix[State.FALL.ordinal()] -= down;
        mix[State.BEAT.ordinal()] = push + down;
        boolean folds = strokes && model.skeleton.folds();
        if (folds) {
            // The folded pose is one of the file's, so elbow, wrist and fingers bend as they were designed to.
            float fold = stroke.elbowFold() * states[State.FALL.ordinal()];
            mix[State.FALL.ordinal()] -= fold;
            mix[State.SNEAK.ordinal()] += fold;
        }
        trail = folds ? (stroke.wristFold() - stroke.elbowFold()) * states[State.FALL.ordinal()] : 0;
        mix[State.BACK.ordinal()] = back;
        mix[State.IDLE.ordinal()] -= push + back;
        if (pinned && model.skeleton.plain()) {
            mix[State.IDLE.ordinal()] += mix[State.WALK.ordinal()] + mix[State.SPRINT.ordinal()];
            mix[State.WALK.ordinal()] = 0;
            mix[State.SPRINT.ordinal()] = 0;
        }
        Arrays.fill(beating, tuning.strength());
        if (!tuning.idle()) {
            beating[State.IDLE.ordinal()] = 0;
        }
        if (!tuning.walk()) {
            beating[State.WALK.ordinal()] = 0;
        }
        beating[State.FALL.ordinal()] *= flight.beating();
        beating[State.BEAT.ordinal()] = beating[State.IDLE.ordinal()];
        beating[State.BACK.ordinal()] = beating[State.IDLE.ordinal()];

        moveLoops(dt);
        moveBones();
        if (pinned) {
            model.skeleton.pin(bones, (states[State.WALK.ordinal()] + states[State.SPRINT.ordinal()]) * (1 - stroke.slanted()), TURN);
        }
        if (strokes) {
            model.skeleton.stroke(bones, stroke, TURN);
        }
        movePoints();
        if (jet != null) {
            jet.turn(points);
        }
        if (engine != null) {
            engine.turn(points);
        }
        if (pinned) {
            model.skeleton.pullBeams(bones, points, POINT);
        }
    }

    private void aim(WingAnimator.Input in, Tuning tuning) {
        Arrays.fill(target, 0);
        float walk = Math.clamp(in.walkSpeed() / WALK, 0, 1);
        if (in.flying()) {
            float running = jet != null && jet.turns() ? walk : 0;
            target[State.FALL.ordinal()] = 1 - running;
            target[State.SPRINT.ordinal()] = running;
        } else if (tuning.jump() && (!in.onGround() || jump.touching()) && !in.sneaking()) {
            // Legs keep swinging in a running jump, and a nozzle that turns stays behind them.
            float running = jet != null && jet.turns() ? walk : 0;
            target[(in.verticalSpeed() < 0 ? State.FALL : State.RISE).ordinal()] = 1 - running;
            target[State.SPRINT.ordinal()] = running;
        } else if (tuning.sneak() && in.sneaking()) {
            target[State.SNEAK.ordinal()] = 1;
        } else if (tuning.sprint() && in.sprinting()) {
            target[State.SPRINT.ordinal()] = 1;
        } else {
            // Out of the way of the arms even where the walk animation is switched off: then it only stops beating.
            target[State.WALK.ordinal()] = walk;
            target[State.IDLE.ordinal()] = 1 - walk;
        }
    }

    private void moveLoops(float dt) {
        for (int i = 0; i < model.head.loops.length; i++) {
            Loop loop = model.head.loops[i];
            int at = i * 12;
            if (loop.steps > 0) {
                double step = time / loop.seconds % 1 * loop.steps;
                int from = (int) step;
                int to = (from + 1) % loop.steps;
                float part = (float) (step - from);
                for (int k = 0; k < 12; k++) {
                    loops[at + k] = loop.frames[from * 12 + k] * (1 - part) + loop.frames[to * 12 + k] * part;
                }
                continue;
            }
            loopTurns[i] = (loopTurns[i] + dt * loop.speed) % 1;
            double angle = loopTurns[i] * TAU;
            if (loop.swing != 0) {
                angle = loop.swing * Math.sin(angle);
            }
            turn(loops, at, loop.center, loop.axis, (float) Math.cos(angle), (float) Math.sin(angle));
        }
    }

    /** Writes the turn around an axis through a point: three rows of four. */
    private static void turn(float[] out, int at, float[] center, float[] axis, float cos, float sin) {
        float x = axis[0];
        float y = axis[1];
        float z = axis[2];
        float rest = 1 - cos;
        out[at] = cos + x * x * rest;
        out[at + 1] = x * y * rest - z * sin;
        out[at + 2] = x * z * rest + y * sin;
        out[at + 4] = y * x * rest + z * sin;
        out[at + 5] = cos + y * y * rest;
        out[at + 6] = y * z * rest - x * sin;
        out[at + 8] = z * x * rest - y * sin;
        out[at + 9] = z * y * rest + x * sin;
        out[at + 10] = cos + z * z * rest;
        for (int row = 0; row < 3; row++) {
            int r = at + row * 4;
            out[r + 3] = center[row] - out[r] * center[0] - out[r + 1] * center[1] - out[r + 2] * center[2];
        }
    }

    private void moveBones() {
        int phases = model.head.phases;
        float step = phase * phases;
        int from = Math.min((int) step, phases - 1);
        int to = (from + 1) % phases;
        float part = step - from;
        int values = BakedModel.BONE_VALUES;
        for (int bone = 0; bone < model.head.bones; bone++) {
            float w = 0;
            float x = 0;
            float y = 0;
            float z = 0;
            float tx = 0;
            float ty = 0;
            float tz = 0;
            float size = 0;
            boolean held = pinned && model.skeleton.still(bone);
            for (int state = 0; state < mix.length; state++) {
                float share = held ? state == State.IDLE.ordinal() ? 1 : 0 : mix[state];
                if (trail != 0 && model.skeleton.onHand(bone)) {
                    share += state == State.SNEAK.ordinal() ? trail : state == State.FALL.ordinal() ? -trail : 0;
                }
                if (Math.abs(share) < 0.0005f) {
                    continue;
                }
                int still = (bone * mix.length + state) * values;
                int pose = still * phases;
                // What the back holds breathes while standing, and not at the pace of a run or a beat.
                float strength = held ? beating[state] * states[state] : beating[state];
                float a = share * strength * (1 - part);
                float b = share * strength * part;
                float c = share * (1 - strength);
                int p = pose + from * values;
                int q = pose + to * values;
                float[] poses = model.poses;
                float[] middle = model.still;
                w += a * poses[p] + b * poses[q] + c * middle[still];
                x += a * poses[p + 1] + b * poses[q + 1] + c * middle[still + 1];
                y += a * poses[p + 2] + b * poses[q + 2] + c * middle[still + 2];
                z += a * poses[p + 3] + b * poses[q + 3] + c * middle[still + 3];
                tx += a * poses[p + 4] + b * poses[q + 4] + c * middle[still + 4];
                ty += a * poses[p + 5] + b * poses[q + 5] + c * middle[still + 5];
                tz += a * poses[p + 6] + b * poses[q + 6] + c * middle[still + 6];
                size += a * poses[p + 7] + b * poses[q + 7] + c * middle[still + 7];
            }
            float s = 2 / Math.max(w * w + x * x + y * y + z * z, 1e-9f);
            int at = bone * 12;
            bones[at] = (1 - s * (y * y + z * z)) * size;
            bones[at + 1] = s * (x * y - w * z) * size;
            bones[at + 2] = s * (x * z + w * y) * size;
            bones[at + 3] = tx;
            bones[at + 4] = s * (x * y + w * z) * size;
            bones[at + 5] = (1 - s * (x * x + z * z)) * size;
            bones[at + 6] = s * (y * z - w * x) * size;
            bones[at + 7] = ty;
            bones[at + 8] = s * (x * z - w * y) * size;
            bones[at + 9] = s * (y * z + w * x) * size;
            bones[at + 10] = (1 - s * (x * x + y * y)) * size;
            bones[at + 11] = tz;
        }
        hangBones();
    }

    /** Puts every joint where the bone it hangs on has it now, and lets the bones turn around their joints. */
    private void hangBones() {
        BakedJoints joints = model.joints;
        for (int bone : joints.order) {
            int parent = joints.parent[bone] * 12;
            // A plate on the back only looks as if it hung on the gear it holds.
            boolean held = pinned && model.skeleton.still(bone);
            float x = joints.at[bone * 3];
            float y = joints.at[bone * 3 + 1];
            float z = joints.at[bone * 3 + 2];
            for (int row = 0; row < 12; row += 4) {
                int at = bone * 12 + row;
                if (parent >= 0 && !held) {
                    int on = parent + row;
                    bones[at + 3] = bones[on] * x + bones[on + 1] * y + bones[on + 2] * z + bones[on + 3];
                }
                bones[at + 3] -= bones[at] * x + bones[at + 1] * y + bones[at + 2] * z;
            }
        }
    }

    private void movePoints() {
        float[] rest = model.rest;
        int count = model.head.points;
        for (int i = 0; i < count; i++) {
            float x = rest[i * 3];
            float y = rest[i * 3 + 1];
            float z = rest[i * 3 + 2];
            int loop = model.loopOf[i] & 0xFF;
            if (loop > 0) {
                int l = (loop - 1) * 12;
                float px = loops[l] * x + loops[l + 1] * y + loops[l + 2] * z + loops[l + 3];
                float py = loops[l + 4] * x + loops[l + 5] * y + loops[l + 6] * z + loops[l + 7];
                z = loops[l + 8] * x + loops[l + 9] * y + loops[l + 10] * z + loops[l + 11];
                x = px;
                y = py;
            }
            float ox = 0;
            float oy = 0;
            float oz = 0;
            for (int k = i * 4; k < i * 4 + 4; k++) {
                float weight = model.weight[k];
                if (weight == 0) {
                    continue;
                }
                int b = (model.bone[k] & 0xFF) * 12;
                ox += weight * (bones[b] * x + bones[b + 1] * y + bones[b + 2] * z + bones[b + 3]);
                oy += weight * (bones[b + 4] * x + bones[b + 5] * y + bones[b + 6] * z + bones[b + 7]);
                oz += weight * (bones[b + 8] * x + bones[b + 9] * y + bones[b + 10] * z + bones[b + 11]);
            }
            points[i * 3] = ox;
            points[i * 3 + 1] = oy;
            points[i * 3 + 2] = oz;
        }
        int[] harmonics = model.head.harmonics;
        for (int h = 0; h < harmonics.length * 2; h++) {
            double angle = TAU * harmonics[h / 2] * (time / model.head.period % 1);
            float wave = (float) (h % 2 == 0 ? Math.cos(angle) : Math.sin(angle));
            int from = h * points.length;
            for (int i = 0; i < points.length; i++) {
                points[i] += wave * model.morph[from + i];
            }
        }
    }

    private static float wrap(float value) {
        return value - (float) Math.floor(value);
    }
}
