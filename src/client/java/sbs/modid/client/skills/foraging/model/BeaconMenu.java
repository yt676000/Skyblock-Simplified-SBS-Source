/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.foraging.model;

import java.util.List;
import java.util.Locale;

/**
 * What the "Tune Frequency" menu shows at one moment, from 20 captures of it (2026-12-28). Pure.
 *
 * <p>Row 2 is the beat to match and row 4 the player's own: seven panes, all gray but one. That one's
 * colour is the colour of the beat, and it moves one pane to the right with every beat. The dials below
 * say in words what the player's own beat is set to.
 *
 * @param target the coloured pane of the beat to match, or null while the row shows none
 * @param own    the coloured pane of the player's beat, or null while the row shows none
 * @param speed  the player's speed, or null while its dial is not there
 * @param pitch  the player's pitch, or null while its dial is not there
 * @param sound  whether the menu's sound is on, or null while its dial is not there
 */
public record BeaconMenu(Pane target, Pane own, Integer speed, Pitch pitch, Boolean sound) {

    public static final int COLOUR_DIAL = 46;
    public static final int SPEED_DIAL = 48;
    public static final int PITCH_DIAL = 50;
    /** Panes in a row; after the last one the beat starts again at the first. */
    public static final int STEPS = 7;

    private static final int TARGET_ROW = 10;
    private static final int OWN_ROW = 28;
    private static final String PANE = "_stained_glass_pane";

    /** A coloured pane: how far along its row, 0 to 6, and its colour as the item id spells it. */
    public record Pane(int step, String colour) {
    }

    /** The three pitches, with the value the note block sound arrives with. */
    public enum Pitch {
        LOW(0.095f), NORMAL(0.794f), HIGH(1.492f);

        private final float value;

        Pitch(float value) {
            this.value = value;
        }

        /** The pitch a sound was played at, or null when it is none of the three. */
        public static Pitch of(float value) {
            for (Pitch pitch : values()) {
                if (Math.abs(pitch.value - value) < 0.02f) {
                    return pitch;
                }
            }
            return null;
        }
    }

    public static BeaconMenu read(List<BeaconPanel> panels) {
        Integer speed = null;
        Pitch pitch = null;
        Boolean sound = null;
        for (BeaconPanel panel : panels) {
            if (panel.slot() == SPEED_DIAL) {
                String value = value(panel, "current speed:");
                speed = value != null && value.matches("\\d") ? Integer.valueOf(value) : null;
            } else if (panel.slot() == PITCH_DIAL) {
                pitch = pitchNamed(value(panel, "current pitch:"));
                String state = value(panel, "sound:");
                sound = state == null ? null : state.equals("enabled");
            }
        }
        return new BeaconMenu(pane(panels, TARGET_ROW), pane(panels, OWN_ROW), speed, pitch, sound);
    }

    /** This reading, with whatever it lacks taken from the one before: a clicked dial is empty for a moment. */
    public BeaconMenu orElse(BeaconMenu before) {
        return new BeaconMenu(target == null ? before.target : target, own == null ? before.own : own,
                speed == null ? before.speed : speed, pitch == null ? before.pitch : pitch,
                sound == null ? before.sound : sound);
    }

    /** Whether this is the tuning menu at all; the beacon's other menus have no such dials. */
    public boolean isTuning() {
        return target != null && own != null && speed != null && pitch != null;
    }

    private static Pane pane(List<BeaconPanel> panels, int row) {
        for (BeaconPanel panel : panels) {
            int step = panel.slot() - row;
            if (step < 0 || step >= STEPS || !panel.itemId().endsWith(PANE)) {
                continue;
            }
            String colour = panel.itemId().substring(0, panel.itemId().length() - PANE.length());
            if (!colour.equals("gray") && !colour.equals("light_gray") && !colour.equals("black")) {
                return new Pane(step, colour);
            }
        }
        return null;
    }

    private static String value(BeaconPanel panel, String key) {
        for (String line : panel.lore()) {
            String lower = line.trim().toLowerCase(Locale.ROOT);
            if (lower.startsWith(key)) {
                return lower.substring(key.length()).trim();
            }
        }
        return null;
    }

    private static Pitch pitchNamed(String name) {
        for (Pitch pitch : Pitch.values()) {
            if (pitch.name().equalsIgnoreCase(name)) {
                return pitch;
            }
        }
        return null;
    }
}
