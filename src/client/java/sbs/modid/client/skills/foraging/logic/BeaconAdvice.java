/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.foraging.logic;

import sbs.modid.client.skills.foraging.model.BeaconMenu;
import sbs.modid.client.skills.foraging.model.BeaconMenu.Pitch;

import java.util.ArrayList;
import java.util.List;

/** Puts the beat to match beside the player's own and says what to change. Pure. */
final class BeaconAdvice {

    /**
     * One property of the beat.
     *
     * @param dial   the slot that changes it
     * @param target what it has to be, or a word for why that is not known yet
     * @param state  whether the player's own matches
     * @param todo   what to click, or null when there is nothing to do
     */
    record Row(String name, int dial, String target, String own, State state, String todo) {
    }

    enum State { MATCHES, CHANGE, UNKNOWN }

    private BeaconAdvice() {
    }

    static List<Row> rows(BeaconMenu menu, Integer targetSpeed, Pitch targetPitch) {
        List<Row> rows = new ArrayList<>(3);
        String colour = words(menu.target().colour());
        boolean sameColour = menu.target().colour().equals(menu.own().colour());
        rows.add(new Row("Colour", BeaconMenu.COLOUR_DIAL, colour, words(menu.own().colour()),
                sameColour ? State.MATCHES : State.CHANGE, sameColour ? null : "click until it is " + colour));
        rows.add(row("Speed", BeaconMenu.SPEED_DIAL, targetSpeed == null ? "measuring" : targetSpeed.toString(),
                menu.speed().toString(), targetSpeed == null ? null : targetSpeed - menu.speed()));
        if (targetPitch == null && Boolean.FALSE.equals(menu.sound())) {
            rows.add(new Row("Pitch", BeaconMenu.PITCH_DIAL, "sound off", words(menu.pitch().name()),
                    State.UNKNOWN, "shift-click to turn the sound on"));
        } else {
            rows.add(row("Pitch", BeaconMenu.PITCH_DIAL,
                    targetPitch == null ? "listening" : words(targetPitch.name()), words(menu.pitch().name()),
                    targetPitch == null ? null : targetPitch.ordinal() - menu.pitch().ordinal()));
        }
        return rows;
    }

    /** A dial that a left click turns up and a right click turns down. */
    private static Row row(String name, int dial, String target, String own, Integer difference) {
        if (difference == null) {
            return new Row(name, dial, target, own, State.UNKNOWN, null);
        }
        if (difference == 0) {
            return new Row(name, dial, target, own, State.MATCHES, null);
        }
        return new Row(name, dial, target, own, State.CHANGE,
                (difference > 0 ? "left-click " : "right-click ") + Math.abs(difference) + "x");
    }

    static boolean allMatch(List<Row> rows) {
        return rows.stream().allMatch(row -> row.state() == State.MATCHES);
    }

    /** {@code light_blue} or {@code LOW} as a player reads it. */
    private static String words(String id) {
        StringBuilder out = new StringBuilder();
        for (String word : id.toLowerCase(java.util.Locale.ROOT).split("_")) {
            out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }
}
