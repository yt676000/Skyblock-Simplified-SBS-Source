/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/**
 * Moves one wearer's wings. Keep one instance per player and call {@link #update} once per frame.
 *
 * <p>Every state only sets targets that are eased towards, and the flap phase is integrated, so
 * switching between standing, walking and sprinting never makes the wings jump.
 *
 * <p>While the wearer's arms swing, the parts of the wings in their reach move out of their way, whatever the state, the settings and the chosen angle say. How far was measured against the arm's own box in a test.
 * Of the cyber wings only the metal arms at the pack do, see {@link #bladesTucked}, so their blades keep the chosen angle.
 */
public final class WingAnimator {
    /**
     * @param flying  held in the air by the wings: they beat all the time, hardest while {@code verticalSpeed} is positive
     * @param landing falling and about to touch the ground
     * @param hover   in {@link HoverMode} what the wearer really does there, {@code null} everywhere else
     */
    public record Input(float walkSpeed, boolean sprinting, boolean sneaking, boolean onGround, float verticalSpeed,
                        boolean flying, boolean landing, Gait hover) {
        public Input(float walkSpeed, boolean sprinting, boolean sneaking, boolean onGround, float verticalSpeed,
                     boolean flying, boolean landing) {
            this(walkSpeed, sprinting, sneaking, onGround, verticalSpeed, flying, landing, null);
        }

        public Input(float walkSpeed, boolean sprinting, boolean sneaking, boolean onGround, float verticalSpeed,
                     boolean flying) {
            this(walkSpeed, sprinting, sneaking, onGround, verticalSpeed, flying, false);
        }

        public Input(float walkSpeed, boolean sprinting, boolean sneaking, boolean onGround, float verticalSpeed) {
            this(walkSpeed, sprinting, sneaking, onGround, verticalSpeed, false);
        }

        /** Whether hovering wings hold still, because the animation of what the wearer does is switched off. */
        boolean rests(boolean idle, boolean walk, boolean sprint) {
            return hover != null && !switch (hover) {
                case IDLE -> idle;
                case WALK -> walk;
                case SPRINT -> sprint;
            };
        }
    }

    /** What someone does with its feet, each with a switch of its own in {@link WingSettings}. */
    public enum Gait { IDLE, WALK, SPRINT }

    private static final float[] FAN = {63, 34, 5, -25};
    private static final float FAN_CENTRE = 18;
    private static final float TAU = (float) (Math.PI * 2);
    /** How fast a pose is taken up, per second. */
    private static final float EASE = 9;
    /** Beats per second while falling, at 100% jump and fall speed. */
    private static final float FALL_FREQUENCY = 1.3f;
    /** Above this many degrees a blade would lean into the head; it gets there softly. */
    private static final float HIGHEST = 67;
    private static final float HIGHEST_SOFT = 6;
    /** So much lower in flight, where the wings lean forward with every push. */
    private static final float HIGHEST_FLIGHT = 16;
    /** Degrees the lower blades rise, so that a leg on its way back does not reach them. */
    private static final float[] OFF_LEGS = {0, 0, 5, 15};
    /** The lowest blade stops here, in degrees, while the legs swing at full speed; the others stop with it. */
    private static final float LOWEST_RUNNING = -8;
    /** Degrees a full push of a jump takes the wings down. */
    private static final float JUMP_STROKE = -34;
    /** Sweep that clears an arm at full swing. Applied in proportion to how fast the wearer walks. */
    private static final float ARM_CLEARANCE_SWEEP = -45;
    /** Degrees the metal arms of the cyber wings fold back at the pack at least, next to swinging arms. */
    static final float BLADE_TUCK = 50;
    /** Folded further than this the two sides would run into each other behind the back. */
    private static final float MIN_SWEEP = -78;
    /** Feathers reach lower than blades, so they fold back this much further while the arms swing. */
    private static final float FEATHER_FOLD = 13;
    /** How far the wings are raised at the top of a wing beat in flight, and how far they come down from there. */
    private static final float FLIGHT_LIFT = 12;
    private static final float FLIGHT_STROKE = 46;
    /** Stronger beats than this would drive the lowest blades of both sides into each other below the wearer. */
    private static final float MAX_FLIGHT_STRENGTH = 1.25f;
    private static final float BLADE_LAG = 0.02f;
    /** How far the wing closes on its way up. */
    private static final float UPSTROKE_FOLD = 0.06f;
    /** Longer frames (alt-tab, lag) are cut to this so the easing stays stable. */
    private static final float MAX_STEP = 0.1f;

    private float phase;
    private float chroma;
    private float sweep = 4 - new WingSettings().backAngle();
    private float lift;
    private float fan = 1;
    private float flap = 1;
    private float frequency = 1 / 3f;
    private float light = 1;
    private float stream;
    private float armSwing;
    private final JumpBeat jump = new JumpBeat();
    private final WingStop stop = new WingStop();
    private final FlightBeat flight = new FlightBeat();
    /** What the renderers turn the finished wing with. */
    final WingStroke stroke = new WingStroke();

    public void update(Input in, WingSettings settings, float seconds) {
        float dt = Math.clamp(seconds, 0, MAX_STEP);
        float walk = settings.walkAnimation ? Math.clamp(in.walkSpeed(), 0, 1) : 0;

        int back = settings.backAngle();
        float toSweep = 4 - 8 * walk - back;
        float toLift = 0;
        float toFan = 1 - 0.03f * walk;
        float toFlap = (settings.idleAnimation ? 1 : 0) * (1 - walk) + 1.45f * walk;
        float toFrequency = 1 / 3f + walk;
        float toLight = 1;
        float toStream = 0.46f * walk;
        float poseEase = EASE;
        // Everything a jump sets off runs on this clock: a jump is over in 0.6 s, so slowing the fall alone cannot be seen.
        float air = settings.fallSpeed() / 100f;
        boolean rests = in.rests(settings.idleAnimation, settings.walkAnimation, settings.sprintAnimation);

        if (in.flying()) {
            toSweep = 8 - back;
            toLift = FLIGHT_LIFT;
            toFan = 1;
            toFlap = rests ? 0 : 0.3f;
            toFrequency = 1;
        } else if (settings.sneakAnimation && in.sneaking()) {
            toSweep = -32 - back;
            toLift = -34;
            toFan = 0.42f;
            toFlap = 0.6f;
            toFrequency = 1 / 3f;
            toLight = 0.6f;
        } else if (settings.sprintAnimation && in.sprinting()) {
            toSweep = -settings.sprintFold() - back;
            toLift = -2;
            toFan = 0.72f;
            toFlap = 1.1f;
            toFrequency = 2.67f;
            toStream = 0.5f;
        }

        jump.update(in, settings.jumpAnimation, air, dt);
        stop.update(in, dt);
        if (settings.jumpAnimation) {
            if ((!in.onGround() || jump.touching()) && !in.sneaking() && !in.flying()) {
                // In a running jump the blades stay as in the run, or their arms' hinges would open and close with every jump.
                float running = settings.style() == WingStyle.CYBER ? Math.clamp(in.walkSpeed(), 0, 1) : 0;
                toSweep = (8 - back) * (1 - running) + toSweep * running;
                boolean falling = in.verticalSpeed() < 0;
                toLift = falling ? 17 : 4;
                toFan = 1;
                toFlap = 0.4f;
                if (falling) toFrequency = FALL_FREQUENCY * air;
                poseEase = EASE * air;
            } else if (jump.settling() && !in.sneaking() && !in.flying()) {
                poseEase = EASE * air;
            }
        }
        float stopping = stop.active() ? settings.stopSpeed() / 100f : 1;
        if (stop.active()) {
            // Also right after a landing, whose calm would hold the wings back.
            poseEase = EASE * stopping;
        }
        if (settings.style() != WingStyle.CYBER) {
            // The arms swing with the walk speed even when the walk animation is switched off or in the air.
            toSweep = Math.min(toSweep, ARM_CLEARANCE_SWEEP * Math.clamp(in.walkSpeed(), 0, 1));
        }
        toSweep = Math.max(toSweep, MIN_SWEEP);

        float ease = 1 - (float) Math.exp(-EASE * stopping * dt);
        float slow = 1 - (float) Math.exp(-poseEase * dt);
        // Folding out of the arms' way never waits.
        sweep += (toSweep - sweep) * (toSweep < sweep ? ease : slow);
        lift += (toLift - lift) * slow;
        fan += (toFan - fan) * slow;
        flap += (toFlap - flap) * ease;
        frequency += (toFrequency - frequency) * ease;
        light += (toLight - light) * ease;
        stream += (toStream - stream) * ease;
        armSwing += (Math.clamp(in.walkSpeed(), 0, 1) - armSwing) * ease;

        flight.rest(rests, dt);
        flight.update(in, settings.speedPercent / 100f,
                Math.min(settings.strengthPercent / 100f, MAX_FLIGHT_STRENGTH), settings.rowingFlight, settings.stopSpeed() / 100f, dt);
        stroke.update(flight, jump, settings.rowingFlight, dt);
        phase = wrap(phase + dt * frequency * settings.speedPercent / 100f);
        chroma = wrap(chroma + dt * (1 / 3f + walk / 3) * settings.chromaSpeedPercent / 100f
                * (settings.reversed ? -1 : 1));
    }

    /** Rotation around the vertical axis in degrees; negative folds the blade back. */
    public float sweepDegrees(int blade, WingSettings settings) {
        return sweep + 6 * swing(blade, 0) * settings.strengthPercent / 100f;
    }

    /** Angle above the horizon in degrees. */
    public float angleDegrees(int blade, WingSettings settings) {
        float moving = 3.5f * swing(blade, 0.6f) + JUMP_STROKE * jump.push();
        float raised = lift + moving * settings.strengthPercent / 100f + flightStroke(blade * BLADE_LAG);
        int last = FAN.length - 1;
        float low = FAN_CENTRE + (FAN[last] - FAN_CENTRE) * fan() + raised + OFF_LEGS[last] * armSwing;
        raised += Math.max(0, LOWEST_RUNNING - low) * armSwing;
        // What is too much for the top blade is too much for all, so the fan keeps its shape.
        float over = Math.max(0, FAN_CENTRE + (FAN[0] - FAN_CENTRE) * fan() + raised - HIGHEST + HIGHEST_FLIGHT * stroke.slanted() + HIGHEST_SOFT);
        return FAN_CENTRE + (FAN[blade] - FAN_CENTRE) * fan() + raised - over
                + HIGHEST_SOFT * (1 - (float) Math.exp(-over / HIGHEST_SOFT)) + OFF_LEGS[blade] * armSwing;
    }

    /** {@link #sweepDegrees} for feather wings, at {@code s} between shoulder (0) and wrist (1), which lags. */
    float sweepAt(float s, WingSettings settings) {
        return sweep - FEATHER_FOLD * armSwing + 6 * wave(s * 1.2f) * settings.strengthPercent / 100f;
    }

    /** How far the whole wing is raised at {@code s}, in degrees. */
    float flapAt(float s, WingSettings settings) {
        float moving = 5 * (0.4f + 0.6f * s) * wave(0.6f + s * 0.9f) + JUMP_STROKE * jump.push();
        // The feathers close up as well, so the wing itself folds less far than the blades do.
        return 0.6f * lift + moving * settings.strengthPercent / 100f + flightStroke(0);
    }

    /** Degrees a wing beat in flight takes a part of the wing down that follows {@code lag} of a beat behind. */
    private float flightStroke(float lag) {
        return -FLIGHT_STROKE * flight.down(lag);
    }

    /** -1..1, where a flying body is in its own up and down. */
    float bob() {
        return flight.bob();
    }

    /** 0..1, how far the wearer's arms swing. */
    float armSwing() {
        return armSwing;
    }

    /** 0..1, how far the wings are folded out of the way of the arms: early, because a slow arm swings far enough already. */
    float tucked() {
        return Math.min(1, 2 * armSwing) * (1 - stroke.slanted());
    }

    /**
     * Degrees the metal arms of the cyber wings fold back at the pack; their first hinge opens as far again. What clears an
     * arm is this and the sweep together, so the less the blades lean back, the further their arms do. The fan stays open in
     * flight, so they make room there as well.
     */
    float bladesTucked() {
        float least = BLADE_TUCK * Math.min(1, 2 * armSwing);
        return Math.max(least, least - ARM_CLEARANCE_SWEEP * armSwing + sweep);
    }

    /** 1 = feathers fully spread. */
    float fan() {
        return fan - UPSTROKE_FOLD * flight.rising();
    }

    /** 0 = folded against the back, 1 = spread, for wings that fold; it breathes with the beat. */
    float unfolded(WingSettings settings) {
        float spread = (float) Math.pow(Math.clamp((fan() - 0.46f) / 0.54f, 0, 1), 1.4);
        spread *= 1 - stroke.elbowFold();
        return Math.clamp(spread * (0.96f + 0.04f * sway(0, settings)), 0, 1);
    }

    /** 0..1, where in its beat the wing is. */
    float phase() {
        return phase;
    }

    /** How far hanging chains stream back, in radians. */
    float stream() {
        return stream;
    }

    /** -1..1, the swing of something that hangs from the wings; {@code delay} in radians. */
    float sway(float delay, WingSettings settings) {
        return wave(delay) * settings.strengthPercent / 100f;
    }

    /** 0..1, how far the colours have run. */
    public float chroma() {
        return chroma;
    }

    public float light(WingSettings settings) {
        return light * settings.glowPercent / 100f;
    }

    private float swing(int blade, float offset) {
        return wave(offset + blade * 0.45f);
    }

    private float wave(float delay) {
        return flap * (float) Math.sin(TAU * phase - delay);
    }

    private static float wrap(float value) {
        return value - (float) Math.floor(value);
    }
}
