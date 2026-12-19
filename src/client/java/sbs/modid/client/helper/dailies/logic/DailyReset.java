/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies.logic;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * When a SkyBlock day's dailies reset.
 *
 * <p><b>Assumption (unverified):</b> Puzzler, Fetchur and the Crimson Isle faction quests all reset
 * at midnight US Eastern time ({@code America/New_York}, so 05:00 UTC in winter and 04:00 UTC in
 * summer) - Hypixel's usual daily reset, not UTC midnight. Not watched happening in game; see
 * {@code docs/knowledge/daily-checklist-reset.md}. A wrong guess is self-healing for every row the tab
 * reads: the tab saying {@code Available} marks the row open again whatever the stored day says.
 */
public final class DailyReset {

    static final ZoneId RESET_ZONE = ZoneId.of("America/New_York");

    private DailyReset() {
    }

    /** The reset day {@code epochMillis} falls in, as {@code yyyy-MM-dd}. */
    public static String dayKey(long epochMillis) {
        return Instant.ofEpochMilli(epochMillis).atZone(RESET_ZONE).toLocalDate().toString();
    }

    /** Milliseconds from {@code epochMillis} to the next reset. */
    public static long millisToReset(long epochMillis) {
        ZonedDateTime now = Instant.ofEpochMilli(epochMillis).atZone(RESET_ZONE);
        ZonedDateTime next = now.toLocalDate().plusDays(1).atStartOfDay(RESET_ZONE);
        return next.toInstant().toEpochMilli() - epochMillis;
    }
}
