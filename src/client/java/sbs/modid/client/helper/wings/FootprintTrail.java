/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The prints someone left, oldest first. A print appears when the walk animation puts that foot straight under the body, so
 * it is where the foot is seen to stand. It is told what the wearer does and looks nothing up itself. Render thread only.
 */
final class FootprintTrail {

    /** Of one wearer at the same time; older ones fade at once. */
    static final int MOST = 9;
    /** So many more may still be fading. */
    private static final int FADING = 3;
    /** How much faster those fade. */
    private static final double HURRY = 6;
    /** From the middle of the body to a foot, in blocks. */
    private static final double TO_FOOT = 2 / 16.0;
    /** A longer way between two moves was a teleport. */
    static final double TELEPORT = 3;
    /** Nearer than this, a new print takes the place of the old one: two would flicker through each other. */
    private static final double SAME_PLACE = 3.5 / 16;
    /** After this far, a landing leaves prints again. */
    private static final double BETWEEN_LANDINGS = 0.5;

    /** Tells what the ground is like. */
    interface Ground {
        /** The place for a print, or {@code null}. */
        FootprintGround.Place find(double x, double y, double z, double forwardX, double forwardZ);

        /** How bright it is there, packed as the game does. */
        int light(double x, double y, double z);

        /** Something that stays equal as long as the block below that place does. */
        Object block(double x, double y, double z);
    }

    /** One print. Its picture is cut to the ground, see {@link FootprintGround}. */
    static final class Print {
        final FootprintGround.Place place;
        /** 1 for a right foot, -1 for a left one. */
        final int side;
        final int number;
        final float forwardX;
        final float forwardZ;
        final int light;
        private final Object block;
        /** Of the parts that stand on it, one bit for each that has ground below it, by {@link FootprintKind}. */
        final int[] standing;
        /** Share of its life that is over, and that the last move added. */
        private double age;
        private double step;
        private boolean hurried;

        private Print(FootprintGround.Place place, int side, int number, double forwardX, double forwardZ,
                      int light, Object block) {
            this.place = place;
            this.side = side;
            this.number = number;
            this.forwardX = (float) forwardX;
            this.forwardZ = (float) forwardZ;
            this.light = light;
            this.block = block;
            this.standing = FootprintShapes.standing(place, side, forwardX, forwardZ);
        }

        /** 0..1, for a frame that lies so far between the last two moves. */
        float age(float partial) {
            return (float) Math.clamp(age - step * (1 - partial), 0, 1);
        }
    }

    private final List<Print> prints = new ArrayList<>();
    private int number;
    private double lastX;
    private double lastY;
    private double lastZ;
    private double lastLegs = Double.NaN;
    private boolean lastGrounded;
    private double landedX = Double.NaN;
    private double landedZ;

    /**
     * The wearer is here now.
     *
     * @param yaw      of the body, in degrees
     * @param legs     how far the walk animation is, in steps: at every half one a foot is under the body
     * @param grounded whether the wearer stands or walks on something
     * @param none     whether the wearer leaves no prints now, for example in water
     * @param share    how much of a print's life has passed since the last call
     */
    void move(double x, double y, double z, float yaw, double legs, boolean grounded, boolean none, double share, Ground ground) {
        for (Print print : prints) {
            print.step = print.hurried ? share * HURRY : share;
            print.age += print.step;
        }
        prints.removeIf(print -> print.age >= 1 || !Objects.equals(print.block, ground.block(print.place.x(), print.place.y(), print.place.z())));

        double before = lastLegs;
        double fromX = lastX;
        double fromY = lastY;
        double fromZ = lastZ;
        boolean landed = grounded && !lastGrounded;
        lastX = x;
        lastY = y;
        lastZ = z;
        lastLegs = legs;
        lastGrounded = grounded;
        double way = Math.hypot(x - fromX, z - fromZ);
        if (Double.isNaN(before) || none || way > TELEPORT || Math.abs(y - fromY) > TELEPORT) {
            // Whoever comes out of the water or arrives somewhere has not landed from a jump.
            lastGrounded = true;
            return;
        }
        double angle = Math.toRadians(yaw);
        double forwardX = -Math.sin(angle);
        double forwardZ = Math.cos(angle);
        if (landed) {
            if (Double.isNaN(landedX) || Math.hypot(x - landedX, z - landedZ) > BETWEEN_LANDINGS) {
                put(x, y, z, forwardX, forwardZ, 1, ground);
                put(x, y, z, forwardX, forwardZ, -1, ground);
                landedX = x;
                landedZ = z;
            }
            return;
        }
        double half = Math.floor(legs + 0.5) - 0.5;
        if (!grounded || way < 1e-4 || before >= half || legs < half) {
            return;
        }
        double between = legs - before > 1 ? 1 : (half - before) / (legs - before);
        put(fromX + (x - fromX) * between, y, fromZ + (z - fromZ) * between, forwardX, forwardZ,
                Math.floorMod((long) Math.floor(half), 2) == 0 ? -1 : 1, ground);
    }

    private void put(double x, double y, double z, double forwardX, double forwardZ, int side, Ground ground) {
        FootprintGround.Place place = ground.find(x - forwardZ * TO_FOOT * side, y, z + forwardX * TO_FOOT * side,
                forwardX, forwardZ);
        if (place == null) {
            return;
        }
        prints.removeIf(old -> Math.hypot(old.place.x() - place.x(), old.place.z() - place.z()) < SAME_PLACE
                && Math.abs(old.place.y() - place.y()) < 0.05);
        prints.add(new Print(place, side, number++, forwardX, forwardZ, ground.light(place.x(), place.y(), place.z()),
                ground.block(place.x(), place.y(), place.z())));
        for (int i = 0; i < prints.size() - MOST; i++) {
            prints.get(i).hurried = true;
        }
        while (prints.size() > MOST + FADING) {
            prints.removeFirst();
        }
    }

    void clear() {
        prints.clear();
        lastLegs = Double.NaN;
        landedX = Double.NaN;
    }

    List<Print> prints() {
        return prints;
    }
}
