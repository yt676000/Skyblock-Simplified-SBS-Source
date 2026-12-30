/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.logic;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.util.PlainText;

import java.util.Locale;

/**
 * Hides the server's RNG Meter lines in dungeons, which name the drop before the case opening has
 * shown it: {@code RNG METER! Reselected the Hot Potato Book for Catacombs - Floor 3! CLICK HERE to
 * select a new drop!}
 *
 * <p>Certainty: {@code UNVERIFIED}. That wording is documented for the dungeon meter but not recorded
 * by this mod, so any server line with the meter's name counts, and what is hidden is logged.
 */
public final class RngMeterLines {

    private RngMeterLines() {
    }

    /** Whether Better Chat's funnel should drop this line. */
    public static boolean shouldHide(String raw) {
        var cfg = ConfigManager.getInstance().get().caseOpening;
        if (!cfg.enabled || !cfg.hideRngMeter || !matches(raw)) {
            return false;
        }
        String island = SkyBlockLocation.island();
        if (!"The Catacombs".equals(island) && !"Dungeon Hub".equals(island)) {
            return false;
        }
        sbs.modid.SkyblockSimplifiedSBS.LOGGER.info("[SBS][Dungeon] case opening hid: {}", PlainText.strip(raw));
        return true;
    }

    /** The meter's name with no sender in front of it, so nobody's chat about the meter is lost. */
    static boolean matches(String raw) {
        String line = PlainText.strip(raw).toLowerCase(Locale.ROOT);
        int meter = line.indexOf("rng meter");
        int colon = line.indexOf(':');
        return meter >= 0 && (colon < 0 || colon > meter);
    }
}
