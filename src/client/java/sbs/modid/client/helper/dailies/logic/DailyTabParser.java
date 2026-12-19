/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies.logic;

import java.util.List;

/**
 * Reads the daily rows out of the tab widgets ({@code TabWidgets.lines()}, colour-stripped, in
 * display order). Pure, so it is unit-tested.
 *
 * <p>Verified ({@code docs/skyblock-ui/hud-sources.md}, Mining and Crimson Isle): the Dwarven Mines
 * {@code Daily Quests:} widget has {@code Puzzler: Available} and {@code Fetchur: Available}; the
 * Crimson Isle has {@code Faction Quests:} followed by one {@code ✖ <quest>} row per open quest, five
 * of them on a fresh day. <b>Unverified:</b> what those rows say once done - no capture has one. So
 * any value other than {@code Available} counts as done, and a finished faction quest is taken to be
 * either a {@code ✔} row or a row that disappears; both give {@code 5 - open}.
 */
public final class DailyTabParser {

    /** What one tab read says. {@code null} / -1: the tab does not show it right now. */
    public record Observation(Boolean puzzlerDone, Boolean fetchurDone, int crimsonDone) {
        public boolean empty() {
            return puzzlerDone == null && fetchurDone == null && crimsonDone < 0;
        }
    }

    static final Observation NOTHING = new Observation(null, null, -1);

    private DailyTabParser() {
    }

    public static Observation parse(List<String> lines) {
        Boolean puzzler = null;
        Boolean fetchur = null;
        int crimson = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith("Puzzler:")) {
                puzzler = !isAvailable(line, "Puzzler:".length());
            } else if (line.startsWith("Fetchur:")) {
                fetchur = !isAvailable(line, "Fetchur:".length());
            } else if (line.startsWith("Faction Quests:")) {
                int open = 0;
                int done = 0;
                for (int j = i + 1; j < lines.size(); j++) {
                    String row = lines.get(j);
                    if (row.startsWith("✖")) {
                        open++;
                    } else if (row.startsWith("✔")) {
                        done++;
                    } else {
                        break;
                    }
                }
                crimson = Math.max(done, Math.max(0, 5 - open));
            }
        }
        if (puzzler == null && fetchur == null && crimson < 0) {
            return NOTHING;
        }
        return new Observation(puzzler, fetchur, crimson);
    }

    private static boolean isAvailable(String line, int from) {
        return line.substring(from).trim().equalsIgnoreCase("Available");
    }
}
