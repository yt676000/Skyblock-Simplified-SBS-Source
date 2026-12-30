/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The jet out of the nozzles of what has an engine: the mecha wings and the jetpack. It is drawn on top of the small flame
 * of the file, which is all there is while the wearer stands. It is one soft hose that is nearly
 * white where it is seen through its middle, so it shows in front of a dark menu as well as in front of a bright sky.
 */
final class JetFlame {

    /** Of a full jet, in pixels. */
    static final float LENGTH = 17;
    private static final float STIFFNESS = 14;
    /** Of the mouth, how wide it starts. */
    private static final float WIDTH = 1.35f;
    /** Share of the length the white core reaches to. */
    private static final float CORE = 0.75f;
    private static final int RINGS = 16;
    private static final int SIDES = 24;
    private static final float TAU = (float) (Math.PI * 2);
    /** The flicker repeats after so many seconds. */
    private static final float PERIOD = 60;
    /** The legs swing backwards at full speed; so far, in degrees, the nozzles turn out of their way, and no further. */
    private static final float LEGS = 90;
    static final float MOST_TILT = 45;
    /** Straight back, for a sprint on the ground, where no engine has to carry anyone. */
    private static final float STRAIGHT_BACK = 90;
    /** Every piece that turns lies wholly so near the middle; in pixels. */
    private static final float NOZZLE = 3.6f;

    /**
     * One mouth. The jet always leaves it straight.
     *
     * @param turned the points of the nozzle and the small flame in it
     * @param pivot  what they turn around, inside the engine
     * @param ball   points around the joint, for a nozzle the file's poses turn as well; else {@code null}
     * @param rim    points around its mouth
     * @param mouth  where that is without a turn
     * @param lean   radians a nozzle without {@code ball} leans back in the file already
     * @param wide   half the width of the mouth, sideways
     * @param deep   the same from front to back
     */
    private record Nozzle(int[] turned, Vector3f pivot, int[] ball, int[] rim, Vector3f mouth, float lean,
                          float wide, float deep) {
    }

    // Scratch objects, render thread only.
    private static final Vector3f MOUTH = new Vector3f();
    private static final Vector3f BALL = new Vector3f();
    private static final Vector3f POINT = new Vector3f();
    private static final Vector3f RADIAL = new Vector3f();
    private static final float[] RING_Y = new float[RINGS + 1];
    private static final float[] RING_Z = new float[RINGS + 1];
    private static final float[] RING_X = new float[RINGS + 1];
    private static final float[] VERTICES = new float[(RINGS + 1) * SIDES * 4];
    private static final int[] COLORS = new int[(RINGS + 1) * SIDES];

    private final Nozzle[] nozzles;
    private final Hinge throttle = new Hinge(STIFFNESS);
    private final Hinge sweep = new Hinge(STIFFNESS);
    /** Radians every nozzle leans back now. */
    private final float[] tilt;
    private float rest;
    private float time;

    private JetFlame(Nozzle... nozzles) {
        this.nozzles = nozzles;
        tilt = new float[nozzles.length];
    }

    /** @return {@code null} for a model without an engine */
    static JetFlame of(BakedModel model, String file) {
        return switch (file) {
            case "mecha", "glass_mecha", "glass_mecha_whole", "glass_mecha_pixel", "glass_mecha_pixel_whole" -> new JetFlame(new Nozzle(pieces(model, 0, 18), new Vector3f(0, -3.94f, 16.41f), null, null,
                    new Vector3f(0, -4.2f, 13.9f), (float) Math.toRadians(6), 1.55f, 0.75f));
            case "jetpack" -> new JetFlame(turning(model, 1), turning(model, -1));
            default -> null;
        };
    }

    private static Nozzle turning(BakedModel model, int side) {
        return new Nozzle(pieces(model, side, 15.8f), new Vector3f(side * 1.94f, -3.8f, 14.25f), around(model, side, 12.9f, 13.5f),
                around(model, side, 11.4f, 12.1f), null, 0, 1.05f, 1.05f);
    }

    /** The points of all pieces that lie wholly at the lower end of the engine, under {@code top}, on one side or, for 0, on both. */
    private static int[] pieces(BakedModel model, int side, float top) {
        int count = model.head.points;
        int[] on = new int[count];
        Map<List<Integer>, Integer> places = new HashMap<>();
        for (int i = 0; i < count; i++) {
            on[i] = i;
            List<Integer> place = List.of(Math.round(model.rest[i * 3] * 500), Math.round(model.rest[i * 3 + 1] * 500),
                    Math.round(model.rest[i * 3 + 2] * 500));
            Integer same = places.putIfAbsent(place, i);
            if (same != null) {
                on[i] = same;
            }
        }
        for (BakedModel.Layer layer : model.head.layers) {
            for (int i = 0; i < layer.corners.length; i++) {
                on[root(on, layer.corners[i])] = root(on, layer.corners[i - i % 4]);
            }
        }
        BitSet out = new BitSet();
        for (int i = 0; i < count; i++) {
            float x = model.rest[i * 3];
            if (model.rest[i * 3 + 2] > top || Math.abs(x) > NOZZLE || x * side < 0 || model.rest[i * 3 + 1] > -2
                    || side == 0 && model.skeleton.onWing(model.bone[i * 4] & 0xFF)) {
                out.set(root(on, i));
            }
        }
        return IntStream.range(0, count).filter(i -> !out.get(root(on, i))).toArray();
    }

    private static int root(int[] on, int point) {
        int at = point;
        while (on[at] != at) {
            on[at] = on[on[at]];
            at = on[at];
        }
        return at;
    }

    /** The opaque points between two heights near one of the jetpack's nozzles. */
    private static int[] around(BakedModel model, int side, float from, float to) {
        BitSet found = new BitSet();
        for (BakedModel.Layer layer : model.head.layers) {
            if (layer.clear() || layer.additive()) {
                continue;
            }
            for (char i : layer.corners) {
                float x = model.rest[i * 3] * side;
                float z = model.rest[i * 3 + 2];
                if (x > 0.3f && x < 3.6f && z > from && z < to && model.rest[i * 3 + 1] < -2) {
                    found.set(i);
                }
            }
        }
        return found.stream().toArray();
    }

    /**
     * @param push of a jump's beat, see {@link JumpBeat#push}
     * @param back whether the engine points straight back in a sprint on the ground; only one that turns as a whole can
     */
    void update(WingAnimator.Input in, float push, boolean back, float dt) {
        time = (time + dt) % PERIOD;
        float walk = Math.clamp(in.walkSpeed(), 0, 1);
        float target;
        if (in.flying()) {
            target = in.verticalSpeed() > 0.05f ? 1.1f : 0.95f;
        } else if (!in.onGround()) {
            target = in.verticalSpeed() > 0 ? 0.95f : 0.75f;
        } else if (in.sneaking()) {
            target = 0;
        } else {
            target = in.sprinting() ? 0.5f : 0.2f * walk;
        }
        boolean straight = back && !turns() && in.sprinting() && in.onGround() && !in.sneaking() && !in.flying();
        float toSweep = straight ? STRAIGHT_BACK : Math.min(MOST_TILT, LEGS * walk);
        for (rest += dt; rest >= Hinge.STEP; rest -= Hinge.STEP) {
            throttle.step(target + 0.4f * push);
            sweep.step(toSweep);
        }
    }

    /** 0 to about 1.3: how much of the full jet there is. */
    float throttle() {
        return throttle.value();
    }

    /** Whether the file has a pose for turned nozzles, as the jetpack's. */
    boolean turns() {
        return nozzles[0].ball != null;
    }

    /** The points that turn with a jet, in order. */
    int[] turned(int nozzle) {
        return nozzles[nozzle].turned;
    }

    int count() {
        return nozzles.length;
    }

    /** Turns nozzles and small flames to where the jets go. */
    void turn(float[] points) {
        for (int n = 0; n < nozzles.length; n++) {
            Nozzle nozzle = nozzles[n];
            float posed = nozzle.lean;
            if (nozzle.ball != null) {
                middle(points, nozzle.rim, MOUTH);
                middle(points, nozzle.ball, BALL);
                posed = (float) Math.atan2(BALL.y - MOUTH.y, BALL.z - MOUTH.z);
            }
            tilt[n] = Math.max(posed, (float) Math.toRadians(sweep.value()));
            if (nozzle.ball != null) {
                tilt[n] = Math.min((float) Math.toRadians(MOST_TILT), tilt[n]);
            }
            float cos = (float) Math.cos(tilt[n] - posed);
            float sin = (float) Math.sin(tilt[n] - posed);
            for (int i : nozzle.turned) {
                float y = points[i * 3 + 1] - nozzle.pivot.y;
                float z = points[i * 3 + 2] - nozzle.pivot.z;
                points[i * 3 + 1] = nozzle.pivot.y + y * cos + z * sin;
                points[i * 3 + 2] = nozzle.pivot.z - y * sin + z * cos;
            }
        }
    }

    /** Lays the middle of a jet out: its first ring is in the mouth. */
    private void lay(int n, float[] points, float length) {
        Nozzle nozzle = nozzles[n];
        float cos = (float) Math.cos(tilt[n]);
        float sin = (float) Math.sin(tilt[n]);
        if (nozzle.ball == null) {
            float turnedCos = (float) Math.cos(tilt[n] - nozzle.lean);
            float turnedSin = (float) Math.sin(tilt[n] - nozzle.lean);
            float y = nozzle.mouth.y - nozzle.pivot.y;
            float z = nozzle.mouth.z - nozzle.pivot.z;
            MOUTH.set(nozzle.mouth.x, nozzle.pivot.y + y * turnedCos + z * turnedSin,
                    nozzle.pivot.z - y * turnedSin + z * turnedCos);
        } else {
            middle(points, nozzle.rim, MOUTH);
        }
        for (int ring = 0; ring <= RINGS; ring++) {
            RING_X[ring] = MOUTH.x;
            RING_Y[ring] = MOUTH.y - sin * length * ring / RINGS;
            RING_Z[ring] = MOUTH.z - cos * length * ring / RINGS;
        }
    }

    private static void middle(float[] points, int[] of, Vector3f out) {
        out.zero();
        for (int i : of) {
            out.add(points[i * 3], points[i * 3 + 1], points[i * 3 + 2]);
        }
        out.div(of.length);
    }

    /** Where the middle of a full-length jet runs, x y z per ring. */
    float[] path(int nozzle, float[] points) {
        lay(nozzle, points, LENGTH * throttle());
        float[] out = new float[(RINGS + 1) * 3];
        for (int ring = 0; ring <= RINGS; ring++) {
            out[ring * 3] = RING_X[ring];
            out[ring * 3 + 1] = RING_Y[ring];
            out[ring * 3 + 2] = RING_Z[ring];
        }
        return out;
    }

    /**
     * @param eye  where the viewer is in the piece's own space, or the direction to them where {@code flat}
     * @param tint the jet's colour, 0xRRGGBB
     */
    void draw(float[] points, Matrix4f matrix, Vector3f eye, boolean flat, int tint, float light, int alpha, VertexConsumer out) {
        float power = throttle();
        float there = Math.clamp((power - 0.04f) * 5, 0, 1) * light * alpha / 255f;
        for (int n = 0; n < nozzles.length; n++) {
            Nozzle nozzle = nozzles[n];
            float flicker = 1 + 0.05f * wave(11, n * 0.37f) + 0.035f * wave(17, n * 0.61f);
            lay(n, points, LENGTH * power * flicker);
            hose(nozzle, matrix, eye, flat, tint, there, n, out);
        }
    }

    private float wave(int perSecond, float shift) {
        return (float) Math.sin(TAU * (time * perSecond / 2 % 1 + shift));
    }

    private void hose(Nozzle nozzle, Matrix4f matrix, Vector3f eye, boolean flat, int tint, float there, int n,
                      VertexConsumer out) {
        for (int ring = 0; ring <= RINGS; ring++) {
            float s = (float) ring / RINGS;
            // Swells a little behind the mouth and then narrows to a tip, with ripples that run down.
            float width = (1 + 0.55f * (float) Math.sin(Math.PI * Math.min(1, s * 1.6f)))
                    * (float) Math.sqrt(Math.max(0, 1 - s * s)) * WIDTH
                    * (1 + 0.07f * s * wave(9, n * 0.3f - s * 2) + 0.04f * s * wave(15, n * 0.7f - s * 3));
            float fade = 1 - s;
            float strength = Math.min(1, 1.9f * fade) * there;
            float core = Math.clamp(1.6f * (1 - s / CORE), 0, 1);
            int next = Math.min(ring + 1, RINGS);
            int before = Math.max(ring - 1, 0);
            float wayY = RING_Y[next] - RING_Y[before];
            float wayZ = RING_Z[next] - RING_Z[before];
            float way = Math.max((float) Math.sqrt(wayY * wayY + wayZ * wayZ), 1e-6f);
            for (int i = 0; i < SIDES; i++) {
                float cos = (float) Math.cos(TAU * i / SIDES);
                float sin = (float) Math.sin(TAU * i / SIDES);
                RADIAL.set(cos, -sin * wayZ / way, sin * wayY / way);
                float x = RING_X[ring] + RADIAL.x * nozzle.wide * width;
                float y = RING_Y[ring] + RADIAL.y * nozzle.deep * width;
                float z = RING_Z[ring] + RADIAL.z * nozzle.deep * width;
                POINT.set(eye);
                if (!flat) {
                    POINT.sub(x, y, z);
                }
                // Thin where it is seen along its skin, so it has no hard edge.
                float facing = Math.clamp(RADIAL.dot(POINT) / Math.max(POINT.length(), 1e-6f), 0, 1);
                matrix.transformPosition(x, y, z, POINT);
                int at = (ring * SIDES + i) * 4;
                VERTICES[at] = POINT.x;
                VERTICES[at + 1] = POINT.y;
                VERTICES[at + 2] = POINT.z;
                VERTICES[at + 3] = strength * Math.min(1, 1.5f * facing);
                COLORS[ring * SIDES + i] = whitened(tint, core * Math.clamp((facing - 0.45f) / 0.4f, 0, 1));
            }
        }
        for (int ring = 0; ring < RINGS; ring++) {
            for (int i = 0; i < SIDES; i++) {
                int j = (i + 1) % SIDES;
                vertex(ring, i, out);
                vertex(ring + 1, i, out);
                vertex(ring + 1, j, out);
                vertex(ring, j, out);
                // The other way round as well: which side is seen depends on the mirrored spaces it is drawn in.
                vertex(ring, j, out);
                vertex(ring + 1, j, out);
                vertex(ring + 1, i, out);
                vertex(ring, i, out);
            }
        }
    }

    private static int whitened(int color, float share) {
        int out = 0;
        for (int channel = 16; channel >= 0; channel -= 8) {
            float part = color >> channel & 0xFF;
            out |= Math.round(part + (255 - part) * 0.95f * share) << channel;
        }
        return out;
    }

    private static void vertex(int ring, int side, VertexConsumer out) {
        int at = (ring * SIDES + side) * 4;
        int alpha = Math.clamp(Math.round(VERTICES[at + 3] * 255), 0, 255);
        out.addVertex(VERTICES[at], VERTICES[at + 1], VERTICES[at + 2], alpha << 24 | COLORS[ring * SIDES + side], 0.5f, 0.5f,
                OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT, 0, 1, 0);
    }
}
