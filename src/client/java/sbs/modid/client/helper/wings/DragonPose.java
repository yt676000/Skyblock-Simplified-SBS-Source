/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import java.util.Arrays;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Where the bones and the skin of a dragon wing are; the same sums as in {@code scripts/cosmetics/dragon_pose.py}.
 * Positions are the wearer's: x sideways, y to the front, z up from the feet, in pixels, for the right wing.
 *
 * <p>Folded, the wing is a Z like a bat's: upper arm down along the back, forearm up to the wrist, fingers
 * down. Every strip of skin runs between two bones and its border lies on them in every pose.
 *
 * <p>The skin keeps the length it has in the open wing. As the bones close in, the spare length first makes it
 * hang through and then lie in pleats. Fully open there is none, and it is flat.
 *
 * <p>Reused every frame, so posing allocates nothing. Render thread only.
 */
final class DragonPose {

    /** Lines of points: the bones, the ridge on the back, and the ways the skin follows along several bones. */
    enum Line {
        UPPER(8, -66, 14, 0, 0),
        FORE(11, 74, 64, -6, -10),
        SPUR(4.2f, -84, -60, 0, -14),
        F0(21.5f, -70, 22, -10, -26),
        F1(20.5f, -76, -9, -8, -20),
        F2(17.5f, -82, -40, -6, -12),
        F3(14.5f, -88, -70, -2, 6),
        BACK(8.6f, 0, 0, 0, 0),
        FORE_DOWN(0, 0, 0, 0, 0),
        FORE_BACK(0, 0, 0, 0, 0),
        UPPER_DOWN(0, 0, 0, 0, 0);

        final float length;
        /** Above the horizon at the bone's root, and how much it bends up to its tip; folded and open. */
        private final float foldedAngle;
        private final float openAngle;
        private final float foldedCurl;
        private final float openCurl;

        Line(float length, float foldedAngle, float openAngle, float foldedCurl, float openCurl) {
            this.length = length;
            this.foldedAngle = foldedAngle;
            this.openAngle = openAngle;
            this.foldedCurl = foldedCurl;
            this.openCurl = openCurl;
        }

        static Line of(String name) {
            return valueOf(name.toUpperCase(java.util.Locale.ROOT));
        }
    }

    /**
     * A strip of skin.
     *
     * @param endA    where its free edge meets the first line, as a share of that line; {@code endB} for the second
     * @param scallop how deep the free edge is cut in between
     * @param arch    form of that cut, smaller is squarer
     * @param front   the skin in front of the arm: its free edge is where the others have their joint
     */
    record Strip(Line a, Line b, int columns, int pleats, float endA, float endB, float scallop, float arch,
                 boolean front) {

        /** @param w 0 at the joint, 1 at the free edge; the result is a share of the lines' length */
        float reach(float w, float v) {
            if (front) {
                float cut = scallop * (float) Math.sin(Math.PI * v);
                return cut + w * (1 - cut);
            }
            return w * (endA + (endB - endA) * v - scallop * (float) Math.pow(4 * v * (1 - v), arch));
        }
    }

    static final Strip[] STRIPS = {
            new Strip(Line.F0, Line.F1, 18, 2, 0.95f, 0.95f, 0.30f, 0.62f, false),
            new Strip(Line.F1, Line.F2, 18, 2, 0.95f, 0.95f, 0.30f, 0.62f, false),
            new Strip(Line.F2, Line.F3, 18, 2, 0.95f, 0.95f, 0.27f, 0.62f, false),
            new Strip(Line.F3, Line.FORE_DOWN, 14, 1, 0.95f, 0.96f, 0.24f, 0.85f, false),
            new Strip(Line.UPPER_DOWN, Line.BACK, 12, 1, 0.96f, 1, 0.20f, 0.85f, false),
            new Strip(Line.UPPER, Line.FORE_BACK, 10, 1, 0, 0, 0.24f, 1, true),
    };
    static final int ROWS = 10;
    static final int MAX_POINTS = (ROWS + 1) * (18 + 1);

    static final int STEPS = 24;
    private static final int POINTS = STEPS + 1;
    /** Values per point: position, then the wing's own front there. */
    private static final int STRIDE = 6;
    private static final int FRAME = 11;
    /** Shoulder joint, inside the back, so that the arm grows out of it. */
    static final float ROOT_X = 2.1f;
    static final float ROOT_Y = -1.9f;
    static final float ROOT_Z = 20.4f;
    /**
     * How far the elbow stands behind the shoulder, to pass behind the wearer's arm. Straight behind: in the
     * wing's own direction, a wing turned far back would slide across to the other one.
     */
    private static final float LEAN = -3;
    /** How much of that lengthens the arm while the wearer stands; in any other direction it stays as long as then. */
    private static final float LEAN_SHARE = 0.36f;
    /** How much further while the arm swings all the way. */
    private static final float AWAY = 12;
    /** Turned further back than this many degrees, the two wings would meet behind the wearer. */
    private static final float MIN_SWEEP = -66;
    private static final float SWEEP_SOFT = 14;
    /** Share of the upper arm that bends into the back. */
    private static final float ROOTED = 0.6f;
    /** Nothing of a wing comes closer to the wearer's middle, so left and right can never touch. */
    static final float MIDDLE = 0.3f;
    private static final float MIDDLE_SOFT = 0.3f;
    /** Distance from the shoulder at which a part of the wing lags behind the most. */
    private static final float REACH = 32;
    /** Share of the open width the skin has when nothing pulls; so while open it is stretched. */
    private static final float NATURAL = 0.965f;
    private static final float MAX_SPARE = 14;

    /** Depth of the folds for a given spare length, both as a share of the current width, for 1 and 2 pleats. */
    private static final int TABLE_SIZE = 60;
    private static final float[] SPARE = new float[TABLE_SIZE + 1];
    private static final float[][] DEPTH = new float[2][TABLE_SIZE + 1];
    /** What only depends on the place in a strip, not on the pose. */
    private static final Fixed[] FIXED = new Fixed[STRIPS.length];

    /** @param reach share along the lines; {@code sag} and {@code pleat} are the two forms a fold is mixed from */
    private record Fixed(float[] reach, float[] width, float[] sag, float[] pleat) {}

    static {
        fillTables();
        DragonPose open = new DragonPose();
        open.set(1, -20, -20, 0, 0, 0, 0, 0);
        for (int i = 0; i < STRIPS.length; i++) {
            FIXED[i] = open.measure(STRIPS[i]);
        }
    }

    private final float[][] lines = new float[Line.values().length][];
    /** For {@link #hard}: origin, direction, up and front (x, y) of each straight piece of a bone. */
    private final float[] frames = new float[STEPS * FRAME];
    /** Where the skin and the root of the arm end inside the wearer's back; as designed they lie on it. */
    private float anchorY = ROOT_Y;
    private float anchorLow = ROOT_Z - Line.BACK.length;
    private final Vector3f elbow = new Vector3f();
    private final Vector3f moved = new Vector3f();
    private final Vector3f point = new Vector3f();
    private final Quaternionf bend = new Quaternionf();
    private float wind;
    private float ripple;

    DragonPose() {
        for (Line line : Line.values()) {
            boolean two = line == Line.FORE_DOWN || line == Line.UPPER_DOWN;
            lines[line.ordinal()] = new float[(two ? 2 * STEPS + 1 : POINTS) * STRIDE];
        }
    }

    /**
     * Lets skin and arm run into the body, so that no edge of them is seen. Call before posing.
     *
     * @param y   how deep, in the wing's own space
     * @param low the lowest point of the skin at the back: below the body it would hang in the air
     */
    void anchor(float y, float low) {
        anchorY = y;
        anchorLow = Math.max(ROOT_Z - Line.BACK.length, low);
    }

    /** Takes the pose the animator is in. */
    void set(WingAnimator animator, WingSettings settings) {
        float open = animator.unfolded(settings);
        float swing = animator.armSwing();
        // Folded, the wing lies flat against the back instead of pointing away from it.
        float folded = -16 - 45 * swing;
        float lift = 0.2f + 0.8f * open;
        float sweep = folded + (animator.sweepAt(0, settings) - folded) * open;
        // Wings that point to the side leave the arm less room than ones that point back.
        float away = AWAY * swing + 0.08f * Math.max(0, sweep + 21);
        set(open, sweep,
                folded + (animator.sweepAt(1, settings) - folded) * open,
                animator.flapAt(0, settings) * lift, animator.flapAt(1, settings) * lift, away,
                Math.clamp(0.6f * swing + 0.25f * animator.sway((float) (-Math.PI / 2), settings), -1, 1),
                animator.phase());
    }

    /**
     * @param open  0 = folded, 1 = spread
     * @param sweep turn around the vertical axis in degrees, negative to the back; at the shoulder and at the tip
     * @param lift  the same upwards
     * @param away  pixels the elbow moves back from the wearer's swinging arm
     * @param wind  pressure on the skin, 1 = from the front. Only what is tight bulges
     * @param time  0..1 and round again, for the ripple of loose skin
     */
    void set(float open, float sweep, float tipSweep, float lift, float tipLift, float away, float wind, float time) {
        this.wind = wind;
        this.ripple = time * (float) (2 * Math.PI);
        bone(Line.UPPER, null, open, 0);
        bone(Line.FORE, Line.UPPER, open, -0.5f * (1 - open));
        bone(Line.SPUR, Line.UPPER, open, 0);
        for (int finger = 0; finger < 4; finger++) {   // folded fingers lie side by side
            bone(Line.values()[Line.F0.ordinal() + finger], Line.FORE, open, (-1.3f + 0.35f * finger) * (1 - open));
        }
        for (int line = 0; line <= Line.F3.ordinal(); line++) {
            turn(lines[line], sweep, tipSweep, lift, tipLift, LEAN, line == Line.UPPER.ordinal());
        }
        dodge(away);
        float[] back = lines[Line.BACK.ordinal()];
        for (int i = 0; i < POINTS; i++) {
            float t = i / (float) STEPS;
            int at = i * STRIDE;
            back[at] = ROOT_X - 0.9f * t;
            back[at + 1] = anchorY;
            back[at + 2] = ROOT_Z + (anchorLow - ROOT_Z) * t;
            back[at + 4] = 1;
        }
        float[] upper = lines[Line.UPPER.ordinal()];
        for (int i = 0; i < POINTS; i++) {
            float left = Math.max(0, 1 - i / (ROOTED * STEPS));
            upper[i * STRIDE + 1] += (anchorY - ROOT_Y) * left * left;
        }
        float[] fore = lines[Line.FORE.ordinal()];
        for (int i = 0; i < POINTS; i++) {
            System.arraycopy(fore, (STEPS - i) * STRIDE, lines[Line.FORE_BACK.ordinal()], i * STRIDE, STRIDE);
        }
        join(Line.FORE_BACK, Line.FORE_DOWN);
        join(Line.UPPER, Line.UPPER_DOWN);
    }

    /** Turns the upper arm so far back that the elbow makes room; it keeps its length, and the rest follows the elbow. */
    private void dodge(float away) {
        float[] upper = lines[Line.UPPER.ordinal()];
        int end = STEPS * STRIDE;
        elbow.set(upper[end] - ROOT_X, upper[end + 1] - ROOT_Y, upper[end + 2] - ROOT_Z);
        float was = elbow.length();
        float arm = elbow.distance(0, LEAN, 0);
        float length = (float) Math.sqrt(arm * arm + LEAN * LEAN - 2 * arm * LEAN * LEAN_SHARE);
        moved.set(elbow).sub(0, away, 0).normalize(length);
        bend.rotationTo(elbow, moved);
        for (int at = 0; at <= end; at += STRIDE) {
            bend.transform(point.set(upper[at] - ROOT_X, upper[at + 1] - ROOT_Y, upper[at + 2] - ROOT_Z).mul(length / was));
            upper[at] = hold(ROOT_X + point.x, MIDDLE, MIDDLE_SOFT);
            upper[at + 1] = ROOT_Y + point.y;
            upper[at + 2] = ROOT_Z + point.z;
        }
        moved.sub(elbow);
        for (int line = Line.FORE.ordinal(); line <= Line.F3.ordinal(); line++) {
            float[] p = lines[line];
            for (int at = 0; at < p.length; at += STRIDE) {
                p[at] = hold(p[at] + moved.x, MIDDLE, MIDDLE_SOFT);
                p[at + 1] += moved.y;
                p[at + 2] += moved.z;
            }
        }
    }

    /** The first line, then the spur. */
    private void join(Line first, Line out) {
        System.arraycopy(lines[first.ordinal()], 0, lines[out.ordinal()], 0, POINTS * STRIDE);
        System.arraycopy(lines[Line.SPUR.ordinal()], STRIDE, lines[out.ordinal()], POINTS * STRIDE, STEPS * STRIDE);
    }

    /** Lays a bone out in the plane of the wing, from the tip of another. */
    private void bone(Line line, Line parent, float open, float back) {
        float[] p = lines[line.ordinal()];
        float[] from = parent == null ? null : lines[parent.ordinal()];
        for (int i = 0; i < 3; i++) {
            p[i] = from == null ? 0 : from[STEPS * STRIDE + i];
        }
        float angle = line.foldedAngle + (line.openAngle - line.foldedAngle) * open;
        float curl = line.foldedCurl + (line.openCurl - line.foldedCurl) * open;
        float step = line.length / STEPS;
        for (int i = 1; i < POINTS; i++) {
            double a = Math.toRadians(angle + curl * (i - 0.5f) / STEPS);
            int at = i * STRIDE;
            p[at] = p[at - STRIDE] + (float) Math.cos(a) * step;
            p[at + 1] = p[at + 1 - STRIDE] + back / STEPS;
            p[at + 2] = p[at + 2 - STRIDE] + (float) Math.sin(a) * step;
        }
    }

    /** Not below {@code least}, without a kink; unchanged from {@code least + soft} on. */
    private static float hold(float value, float least, float soft) {
        if (value > least + soft) {
            return value;
        }
        float into = Math.max(0, value - least + soft);
        return least + into * into / (4 * soft);
    }

    /**
     * Turns a line around the shoulder, its outer points by another angle than the inner ones.
     *
     * @param behind added to y, for the upper arm growing from the shoulder to the elbow
     */
    private static void turn(float[] p, float sweep, float tipSweep, float lift, float tipLift, float behind,
                             boolean growing) {
        for (int at = 0; at < p.length; at += STRIDE) {
            float left = 1 - at / (float) (p.length - STRIDE);
            float x = p[at];
            float y = p[at + 1];
            float z = p[at + 2];
            float s = Math.min(1, (float) Math.sqrt(x * x + y * y + z * z) / REACH);
            double a = Math.toRadians(hold(sweep + (tipSweep - sweep) * s, MIN_SWEEP, SWEEP_SOFT));
            double b = Math.toRadians(lift + (tipLift - lift) * s);
            float cosA = (float) Math.cos(a);
            float sinA = (float) Math.sin(a);
            float cosB = (float) Math.cos(b);
            float sinB = (float) Math.sin(b);
            float out = x * cosB - z * sinB;
            p[at] = hold(ROOT_X + out * cosA - y * sinA, MIDDLE, MIDDLE_SOFT);
            p[at + 1] = ROOT_Y + out * sinA + y * cosA + (growing ? behind * (1 - left * left) : behind);
            p[at + 2] = ROOT_Z + x * sinB + z * cosB;
            p[at + 3] = -sinA;
            p[at + 4] = cosA;
            p[at + 5] = 0;
        }
    }

    private static float at(float[] line, int index, float mix, int axis) {
        float from = line[index * STRIDE + axis];
        return from + (line[(index + 1) * STRIDE + axis] - from) * mix;
    }

    private Fixed measure(Strip strip) {
        int columns = strip.columns + 1;
        int count = (ROWS + 1) * columns;
        Fixed fixed = new Fixed(new float[count], new float[count], new float[columns], new float[columns]);
        float[] a = lines[strip.a.ordinal()];
        float[] b = lines[strip.b.ordinal()];
        for (int column = 0; column < columns; column++) {
            float v = column / (float) strip.columns;
            fixed.sag[column] = -(float) Math.sin(Math.PI * v);
            fixed.pleat[column] = (float) Math.sin(2 * Math.PI * strip.pleats * v);
            for (int row = 0; row <= ROWS; row++) {
                int i = row * columns + column;
                float u = strip.reach(row / (float) ROWS, v);
                fixed.reach[i] = u;
                fixed.width[i] = NATURAL * width(a, b, u);
            }
        }
        return fixed;
    }

    private static float width(float[] a, float[] b, float u) {
        float sum = 0;
        for (int axis = 0; axis < 3; axis++) {
            float d = point(a, u, axis) - point(b, u, axis);
            sum += d * d;
        }
        return (float) Math.sqrt(sum);
    }

    /** One coordinate of the place at {@code u}, 0..1 of the line. */
    private static float point(float[] line, float u, int axis) {
        float place = u * (line.length / STRIDE - 1);
        int index = Math.min((int) place, line.length / STRIDE - 2);
        return at(line, index, place - index, axis);
    }

    /** For tests: the place at {@code u} of a line. */
    float point(Line line, float u, int axis) {
        return point(lines[line.ordinal()], u, axis);
    }

    /** Writes x, y, z of the strip's corners, row by row from the joint, {@code columns + 1} in each. */
    void skin(int index, float[] out) {
        Strip strip = STRIPS[index];
        Fixed fixed = FIXED[index];
        float[] a = lines[strip.a.ordinal()];
        float[] b = lines[strip.b.ordinal()];
        float[] depths = DEPTH[strip.pleats - 1];
        int columns = strip.columns + 1;
        for (int i = 0; i < fixed.reach.length; i++) {
            int column = i % columns;
            float v = column / (float) strip.columns;
            float u = fixed.reach[i];
            float placeA = u * (a.length / STRIDE - 1);
            int indexA = Math.min((int) placeA, a.length / STRIDE - 2);
            float mixA = placeA - indexA;
            float placeB = u * (b.length / STRIDE - 1);
            int indexB = Math.min((int) placeB, b.length / STRIDE - 2);
            float mixB = placeB - indexB;
            float ax = at(a, indexA, mixA, 0);
            float ay = at(a, indexA, mixA, 1);
            float az = at(a, indexA, mixA, 2);
            float dx = at(b, indexB, mixB, 0) - ax;
            float dy = at(b, indexB, mixB, 1) - ay;
            float dz = at(b, indexB, mixB, 2) - az;
            float width = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float spare = Math.clamp(fixed.width[i] / Math.max(width, 0.05f), 1, MAX_SPARE);
            float pleated = pleated(spare);
            float loose = Math.min(1, (spare - 1) * 2);
            float depth = lookUp(depths, spare) * ((1 - pleated) * fixed.sag[column] + pleated * fixed.pleat[column]) * width
                    + 0.085f * wind * width * fixed.sag[column] * (1 - loose);
            if (loose > 0 && wind != 0) {
                depth -= loose * 0.22f * (float) Math.sin(v * 9 + u * 7 - ripple) * fixed.sag[column]
                        * Math.abs(wind) * Math.min(1, width / 3);
            }
            float nx = at(a, indexA, mixA, 3) * (1 - v) + at(b, indexB, mixB, 3) * v;
            float ny = at(a, indexA, mixA, 4) * (1 - v) + at(b, indexB, mixB, 4) * v;
            float scale = depth / Math.max(1e-4f, (float) Math.sqrt(nx * nx + ny * ny));
            out[i * 3] = hold(ax + dx * v + nx * scale, MIDDLE, MIDDLE_SOFT);
            out[i * 3 + 1] = ay + dy * v + ny * scale;
            out[i * 3 + 2] = az + dz * v;
        }
    }

    /** Writes x, y, z of every corner of a bone's scales and horns. */
    void hard(DragonWings.Part part, float[] out) {
        float[] p = lines[part.bone().ordinal()];
        for (int i = 0; i < STEPS; i++) {
            int at = i * STRIDE;
            float dx = p[at + STRIDE] - p[at];
            float dy = p[at + STRIDE + 1] - p[at + 1];
            float dz = p[at + STRIDE + 2] - p[at + 2];
            float fx = (p[at + 3] + p[at + STRIDE + 3]) / 2;
            float fy = (p[at + 4] + p[at + STRIDE + 4]) / 2;
            // up = direction x front; the front has no z
            float ux = -dz * fy;
            float uy = dz * fx;
            float uz = dx * fy - dy * fx;
            float length = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            float[] f = frames;
            int to = i * FRAME;
            f[to] = p[at];
            f[to + 1] = p[at + 1];
            f[to + 2] = p[at + 2];
            f[to + 3] = dx;
            f[to + 4] = dy;
            f[to + 5] = dz;
            f[to + 6] = ux / length;
            f[to + 7] = uy / length;
            f[to + 8] = uz / length;
            f[to + 9] = fx;
            f[to + 10] = fy;
        }
        float[] f = frames;
        float[] c = part.corners();
        int[] segments = part.segments();
        for (int i = 0; i < segments.length; i++) {
            int at = segments[i] * FRAME;
            int from = i * DragonWings.STRIDE;
            float along = c[from];
            float up = c[from + 1];
            float front = c[from + 2];
            out[i * 3] = hold(f[at] + f[at + 3] * along + f[at + 6] * up + f[at + 9] * front, MIDDLE, MIDDLE_SOFT);
            out[i * 3 + 1] = f[at + 1] + f[at + 4] * along + f[at + 7] * up + f[at + 10] * front;
            out[i * 3 + 2] = f[at + 2] + f[at + 5] * along + f[at + 8] * up;
        }
    }

    /** 0 = the skin hangs through in one bow, towards 1 = it lies in pleats. */
    private static float pleated(float spare) {
        float m = Math.clamp((spare - 1.02f) / 0.9f, 0, 1);
        return 0.85f * m * m * (3 - 2 * m);
    }

    private static float lookUp(float[] depths, float spare) {
        int found = Arrays.binarySearch(SPARE, spare);
        if (found >= 0) {
            return depths[found];
        }
        int after = Math.min(-found - 1, TABLE_SIZE);
        float mix = (spare - SPARE[after - 1]) / (SPARE[after] - SPARE[after - 1]);
        return depths[after - 1] + (depths[after] - depths[after - 1]) * mix;
    }

    /** Finds for every spare length the depth at which the fold's line is exactly that long. */
    private static void fillTables() {
        SPARE[0] = 1;
        double first = 0.0005;
        for (int i = 0; i < TABLE_SIZE; i++) {
            SPARE[i + 1] = (float) (1 + first * Math.pow(MAX_SPARE / first, i / (TABLE_SIZE - 1.0)));
            for (int pleats = 1; pleats <= DEPTH.length; pleats++) {
                float low = 0;
                float high = 40;
                for (int step = 0; step < 30; step++) {
                    float middle = (low + high) / 2;
                    if (foldLength(middle, SPARE[i + 1], pleats) < SPARE[i + 1]) {
                        low = middle;
                    } else {
                        high = middle;
                    }
                }
                DEPTH[pleats - 1][i + 1] = low;
            }
        }
    }

    private static float foldLength(float depth, float spare, int pleats) {
        int steps = 96;
        float pleated = pleated(spare);
        double length = 0;
        double before = 0;
        for (int i = 1; i <= steps; i++) {
            double v = i / (double) steps;
            double y = depth * (-(1 - pleated) * Math.sin(Math.PI * v) + pleated * Math.sin(2 * Math.PI * pleats * v));
            length += Math.hypot(y - before, 1.0 / steps);
            before = y;
        }
        return (float) length;
    }
}
