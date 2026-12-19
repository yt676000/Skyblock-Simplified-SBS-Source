/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.alert.Alerts;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;

/**
 * Warns once when the bait the rod is using drops to the player's threshold.
 *
 * <p>The count is {@link FishingTracker#remainingOf}, the same figure the Baits Left chip shows
 * (Hypixel's "Baits Remaining" off the rod when it is there). The decision is {@link #crossed}, a
 * pure function, so the edge rule is testable without a client: one alert per drop to the
 * threshold, re-armed only once the count is back above it (a restock) or the bait changes.
 */
public final class LowBaitWarning {

    private static final LowBaitWarning INSTANCE = new LowBaitWarning();
    private static final int CHECK_TICKS = 20;

    private String lastBait;
    private int lastCount = -1;
    private int ticks;

    private LowBaitWarning() {
    }

    public static LowBaitWarning getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.FishingSettings cfg() {
        return ConfigManager.getInstance().get().fishing;
    }

    public static boolean on() {
        SBSConfig.FishingSettings cfg = cfg();
        return cfg.enabled && cfg.lowBaitWarning;
    }

    /** Whether {@code now} is the first reading at or below {@code threshold} after one above it. */
    public static boolean crossed(int previous, int now, int threshold) {
        return previous > threshold && now >= 0 && now <= threshold;
    }

    /** Called once per tick while fishing; checks once a second. */
    public void onClientTick() {
        if (++ticks % CHECK_TICKS != 0) {
            return;
        }
        FishingTracker tracker = FishingTracker.getInstance();
        String bait = tracker.currentBaitId();
        if (bait == null) {
            return;
        }
        int count = tracker.remainingOf(bait);
        if (!bait.equals(lastBait)) {
            lastBait = bait;
            lastCount = count;
            return;
        }
        int threshold = Math.max(0, cfg().lowBaitThreshold);
        if (crossed(lastCount, count, threshold)) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Fishing] low bait: {} x{} (threshold {})", bait, count, threshold);
            Alerts.send(Alerts.Alert.of("Low Bait",
                    count + " bait left - restock soon."), cfg().lowBaitChannels);
        }
        lastCount = count;
    }

    public void onWorldChange() {
        lastBait = null;
        lastCount = -1;
    }
}
