/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.build.model;

import java.util.Locale;

/**
 * A freecam camera placement: position and viewing angle, so two takes can be filmed from exactly the
 * same spot. Mutable public fields because the config stores it as JSON.
 */
public final class CameraShot {

    /** The name used when the player gives none. */
    public static final String DEFAULT_NAME = "last";

    public double x;
    public double y;
    public double z;
    public float yaw;
    public float pitch;
    /** The island it was saved on, or empty when unknown: the same numbers mean another place elsewhere. */
    public String island = "";

    /** For Gson. */
    public CameraShot() {
    }

    public CameraShot(double x, double y, double z, float yaw, float pitch, String island) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.island = island == null ? "" : island;
    }

    /** Whether it can be used on {@code current}; an unknown island on either side does not refuse. */
    public boolean fits(String current) {
        return island == null || island.isEmpty() || current == null || current.isEmpty()
                || island.equalsIgnoreCase(current);
    }

    /** The stored form of a typed name: one lower-case word, {@link #DEFAULT_NAME} when empty. */
    public static String name(String typed) {
        String name = typed == null ? "" : typed.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-");
        return name.isEmpty() ? DEFAULT_NAME : name;
    }

    /**
     * Typed coordinates, {@code x y z} or {@code x y z yaw pitch}, or {@code null} when {@code typed}
     * is not that. Without angles the given ones are kept.
     */
    public static CameraShot parse(String typed, float yaw, float pitch) {
        String[] parts = typed == null ? new String[0] : typed.trim().split("\\s+");
        if (parts.length != 3 && parts.length != 5) {
            return null;
        }
        double[] values = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                values[i] = Double.parseDouble(parts[i]);
            } catch (NumberFormatException e) {
                return null;
            }
            if (!Double.isFinite(values[i])) {
                return null;
            }
        }
        return new CameraShot(values[0], values[1], values[2],
                parts.length == 5 ? (float) values[3] : yaw,
                parts.length == 5 ? (float) Math.max(-90, Math.min(90, values[4])) : pitch, "");
    }

    /** As {@code /sbs freecam tp} takes it. */
    public String coordinates() {
        return String.format(Locale.ROOT, "%.3f %.3f %.3f %.2f %.2f", x, y, z, yaw, pitch);
    }
}
