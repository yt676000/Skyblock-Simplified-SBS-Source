/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/** The shapes of the light trail. The names are saved in the config: never rename one. */
public enum TrailKind {
    BAND("Band", "One broad band of light from the middle of your back.", 1, 1.05f, 0.2f, 0),
    TWIN("Twin lines", "Two lines from your shoulders, or from the tips of your wings if you set them wider apart.",
            2, 1.3f, 0.085f, 0.36f),
    THREADS("Threads", "Five thin threads that wind around each other.", 5, 1.0f, 0.03f, 0.26f);

    private static final float TAU = (float) (Math.PI * 2);
    /** How far the threads run while they go around once, in blocks. */
    private static final float WINDING = 3.2f;

    private final String label;
    private final String description;
    final int strands;
    /** Of the middle above the feet, in blocks. */
    final float height;
    /** Of one strand, from its middle to its edge, in blocks. */
    final float halfWidth;
    /** From the middle to a strand, in blocks. */
    private final float reach;

    TrailKind(String label, String description, int strands, float height, float halfWidth, float reach) {
        this.label = label;
        this.description = description;
        this.strands = strands;
        this.height = height;
        this.halfWidth = halfWidth;
        this.reach = reach;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    /** How far a strand is to the side of the middle, in blocks. @param along how far the trail has run there */
    float side(int strand, double along) {
        return switch (this) {
            case BAND -> 0;
            case TWIN -> strand == 0 ? -reach : reach;
            case THREADS -> reach * (float) Math.cos(turn(strand, along));
        };
    }

    /** The same upwards. */
    float up(int strand, double along) {
        return this == THREADS ? reach * (float) Math.sin(turn(strand, along)) : 0;
    }

    /** Every other thread goes round the other way, so that they cross. */
    private double turn(int strand, double along) {
        double turned = along % WINDING / WINDING;
        return TAU * ((strand % 2 == 0 ? turned : -turned) + strand / (double) strands);
    }
}
