/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import org.joml.Vector3f;

/**
 * The small steam engine on the back of the steam glider wings. Its nozzle swings back the faster the wearer goes, the
 * cogwheels beside it turn with it, the needle of the pressure dial follows the load, and square puffs of steam leave the
 * nozzle and, with every beat of the wings, the hinges. All of it depends on more than a pose of the file could hold, so
 * the file only says which points belong to what, see {@link Parts}. Render thread only.
 */
final class SteamEngine {

    /** Which points move, each as the first and the one after the last, and what they turn around; places in pixels. */
    static final class Parts {
        /** y and z of the axle the nozzle and its cogwheels turn on. */
        float[] axle;
        /** x and z of the middle of the dial. */
        float[] dial;
        int[] nozzle;
        int[] wheels;
        int[] needle;
        /** Puffs are cubes of eight points that all lie where the puff begins. */
        int[] jet;
        int[] shoulder;
        int[] elbow;
    }

    /** Degrees back: slow flight, any sprint, a walk. Straight down while hovering or standing. */
    static final float SLOW = 25;
    static final float SPRINT = 45;
    private static final float WALK = 12;
    /** The cogwheels turn so many times as far as the nozzle. */
    private static final float GEAR = 3;
    /** Load of the engine, 0 to 1. */
    private static final float REST = 0.12f;
    private static final float WALKING = 0.13f;
    private static final float RUNNING = 0.85f;
    private static final float HOVERING = 0.5f;
    private static final float GLIDING = 0.65f;
    private static final float FALLING = 0.35f;
    /** Degrees of the needle without load, clockwise from the top, and how far full load takes it. */
    private static final float NEEDLE_ZERO = -105;
    private static final float NEEDLE_WAY = 200;
    /** Per second. */
    private static final float LOAD_EASE = 9;
    private static final float SWING_EASE = 6;
    private static final int CORNERS = 8;
    private static final float TAU = (float) (Math.PI * 2);
    /** The steam's clock starts again after so many turns, where every wave of the needle does as well. */
    private static final int TURNS = 1000;

    // Scratch objects, render thread only.
    private static final Vector3f MIDDLE = new Vector3f();
    private static final Vector3f WAY = new Vector3f();

    private final Parts parts;
    private final int jets;
    private final int shoulders;
    /** How solid every puff is: those of the nozzle, of the shoulder, of the elbow. */
    private final float[] solid;
    private float load = REST;
    private float tilt;
    private double steam;
    private double beat;
    private float lastPhase;
    private float strength;

    SteamEngine(Parts parts) {
        this.parts = parts;
        jets = count(parts.jet);
        shoulders = count(parts.shoulder);
        solid = new float[jets + shoulders + count(parts.elbow)];
    }

    private static int count(int[] range) {
        return (range[1] - range[0]) / CORNERS;
    }

    /**
     * @param phase    0..1, where in their beat the wings are
     * @param strength 0..1, how much of it is to be seen
     */
    void update(WingAnimator.Input in, float phase, float strength, float dt) {
        float walk = Math.clamp(in.walkSpeed(), 0, 1);
        float toLoad;
        float toTilt;
        if (in.flying()) {
            // In hover mode the wings do not see the feet any more, only what they do.
            float moves = in.hover() == null ? walk : in.hover() == WingAnimator.Gait.IDLE ? 0 : 1;
            boolean sprints = in.hover() == null ? in.sprinting() : in.hover() == WingAnimator.Gait.SPRINT;
            toLoad = HOVERING + ((sprints ? 1 : GLIDING) - HOVERING) * moves;
            toTilt = (sprints ? SPRINT : SLOW) * moves;
        } else if (in.sneaking()) {
            toLoad = 0;
            toTilt = 0;
        } else {
            boolean sprints = in.sprinting();
            toTilt = sprints ? SPRINT * walk : WALK * walk;
            toLoad = !in.onGround() ? in.verticalSpeed() < 0 ? FALLING : 1
                    : sprints ? REST + (RUNNING - REST) * walk : REST + WALKING * walk;
        }
        load += (toLoad - load) * (1 - (float) Math.exp(-LOAD_EASE * dt));
        tilt += (toTilt - tilt) * (1 - (float) Math.exp(-SWING_EASE * dt));
        steam = (steam + dt * (0.45 + 0.9 * load)) % TURNS;
        // Only the steps of the beat count: the wings change to another beat when they take off.
        float step = phase - lastPhase;
        beat = (beat + step - Math.floor(step)) % TURNS;
        lastPhase = phase;
        this.strength = Math.clamp(strength, 0, 1);
    }

    /** 0 to 1. */
    float load() {
        return load;
    }

    /** Degrees the nozzle leans back. */
    float tilt() {
        return tilt;
    }

    /** Degrees clockwise from the top; it never stands quite still. Green up to -13, yellow up to 65, red above. */
    float needle() {
        double turn = TAU * steam;
        double tremble = 3.2 * Math.sin(3.1 * turn) + 2.2 * Math.sin(7.3 * turn + 1) + 1.2 * Math.sin(12.7 * turn + 2);
        return NEEDLE_ZERO + NEEDLE_WAY * load + (1 + 0.6f * load) * (float) tremble;
    }

    /** 0..1, how solid a puff is. */
    float solid(int puff) {
        return solid[puff];
    }

    /** Whether it moves a point the back would hold still. */
    boolean moves(int point) {
        return in(parts.nozzle, point) || in(parts.wheels, point) || in(parts.needle, point) || in(parts.jet, point)
                || in(parts.shoulder, point) || in(parts.elbow, point);
    }

    private static boolean in(int[] range, int point) {
        return point >= range[0] && point < range[1];
    }

    /** Moves its points from where the back holds them. */
    void turn(float[] points) {
        swing(points, parts.nozzle, tilt);
        swing(points, parts.wheels, GEAR * tilt);
        float needle = (float) Math.toRadians(needle());
        turn(points, parts.needle, 0, parts.dial, (float) Math.cos(needle), (float) Math.sin(needle));
        for (int i = 0; i < jets; i++) {
            double way = steam + (double) i / jets;
            float u = (float) (way - Math.floor(way));
            int seed = i * 31 + (int) way * 1009;
            // Spread to the back only, or it would run down inside the legs.
            WAY.set(random(seed) * (0.9f + 1.3f * u), (random(seed + 1) - 1) * 0.5f * (0.5f + u), -(1.8f + 9.5f * load) * u);
            puff(points, parts.jet[0] + i * CORNERS, (0.28f + 0.62f * u) * (0.75f + 0.25f * random(seed + 2)));
            solid[i] = 0.75f * (float) Math.pow(1 - u, 1.1) * Math.min(1, u * 9) * Math.clamp(load * 5, 0, 1);
        }
        swing(points, parts.jet, tilt);
        hiss(points, parts.shoulder, jets, 0.17f);
        hiss(points, parts.elbow, jets + shoulders, 0.15f);
    }

    /** Wisps out of a hinge, once with every beat. */
    private void hiss(float[] points, int[] range, int first, float size) {
        int count = count(range);
        for (int i = 0; i < count; i++) {
            double way = beat + 1 - 0.3 * i / count;
            float u = (float) (way - Math.floor(way));
            int seed = i * 31 + first;
            float x = random(seed);
            float y = random(seed + 1);
            float z = random(seed + 2);
            WAY.set((0.9f + 0.5f * x) * u * 1.3f + x * 0.22f, (-0.9f + 0.4f * y) * u * 1.3f + y * 0.22f,
                    (1.6f + 0.6f * z) * u * 1.3f + z * 0.22f);
            puff(points, range[0] + i * CORNERS, size * (1 + 1.9f * u));
            solid[first + i] = 0.55f * (float) Math.pow(1 - u, 1.2) * Math.min(1, u * 8) * strength;
        }
    }

    /** Lays a cube, {@link #WAY} from where its points lie, half as wide as {@code size}. */
    private static void puff(float[] points, int first, float size) {
        MIDDLE.set(points[first * 3], points[first * 3 + 1], points[first * 3 + 2]).add(WAY);
        for (int i = 0; i < CORNERS; i++) {
            int at = (first + i) * 3;
            points[at] = MIDDLE.x + ((i + 1 & 2) == 0 ? -size : size);
            points[at + 1] = MIDDLE.y + ((i & 2) == 0 ? -size : size);
            points[at + 2] = MIDDLE.z + ((i & 4) == 0 ? -size : size);
        }
    }

    private void swing(float[] points, int[] range, float degrees) {
        double angle = Math.toRadians(degrees);
        turn(points, range, 1, parts.axle, (float) Math.cos(angle), (float) Math.sin(angle));
    }

    /** Turns x (0) or y (1) and z around a middle, what points up towards the greater x or y. */
    private static void turn(float[] points, int[] range, int across, float[] middle, float cos, float sin) {
        for (int i = range[0]; i < range[1]; i++) {
            float a = points[i * 3 + across] - middle[0];
            float z = points[i * 3 + 2] - middle[1];
            points[i * 3 + across] = middle[0] + a * cos + z * sin;
            points[i * 3 + 2] = middle[1] - a * sin + z * cos;
        }
    }

    /** -1..1, always the same for a seed. */
    private static float random(int seed) {
        int mixed = seed * 0x9E3779B9;
        mixed = (mixed ^ mixed >>> 15) * 0x85EBCA6B;
        return ((mixed ^ mixed >>> 13) & 0xFFFF) / 32767.5f - 1;
    }
}
