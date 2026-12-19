/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.stash.logic;

import sbs.modid.client.core.alert.Alerts;
import sbs.modid.client.core.alert.ClickableAlert;
import sbs.modid.client.core.audio.SbsAudio;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.util.NumberDisplay;

/**
 * Turns Hypixel's "You have N items stashed away!" into a reminder with a click on /pickupstash.
 *
 * <p>Read-only: it never runs /pickupstash itself, the player clicks. A per-kind cooldown keeps the
 * notice Hypixel repeats on every lobby join from becoming a stream of alerts.
 */
public final class StashReminder {

    private static final StashReminder INSTANCE = new StashReminder();

    private final long[] lastAlertAt = new long[StashChat.Kind.values().length];

    private StashReminder() {
    }

    public static StashReminder getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.StashReminderSettings cfg() {
        return ConfigManager.getInstance().get().stashReminder;
    }

    public void onChat(String plain) {
        SBSConfig.StashReminderSettings cfg = cfg();
        if (!cfg.enabled) {
            return;
        }
        StashChat.Notice notice = StashChat.parse(plain);
        if (notice == null || notice.amount() < cfg.minimumAmount) {
            return;
        }
        long now = System.currentTimeMillis();
        int slot = notice.kind().ordinal();
        if (now - lastAlertAt[slot] < cfg.cooldownMinutes * 60_000L) {
            return;
        }
        lastAlertAt[slot] = now;
        boolean items = notice.kind() == StashChat.Kind.ITEMS;
        String what = items ? (notice.amount() == 1 ? "item" : "items")
                : (notice.amount() == 1 ? "material" : "materials");
        ClickableAlert.send("stash_reminder",
                new Alerts.Alert("Stash not empty",
                        NumberDisplay.format(notice.amount()) + " " + what + " in your stash",
                        SbsAudio.Tone.CHIME, null),
                cfg.notifyChannels, "/pickupstash", "Pick up");
    }
}
