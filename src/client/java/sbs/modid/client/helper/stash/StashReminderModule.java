/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.stash;

import sbs.modid.client.core.alert.AlertChannelRows;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.ModuleSubgroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.ArrayList;
import java.util.List;

/** Stash Reminder: a chat parser and an alert with a click on /pickupstash. Never runs it itself. */
public final class StashReminderModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public StashReminderModule() {
    }

    @Override
    public String id() {
        return "stash_reminder";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.QUALITY_OF_LIFE;
    }

    @Override
    public ModuleSubgroup subgroup() {
        return ModuleSubgroup.TIMERS;
    }

    @Override
    public String displayName() {
        return "Stash Reminder";
    }

    @Override
    public String description() {
        return "Reminds you when items or materials sit in your stash, with a click to pick them up";
    }

    @Override
    public int accentColor() {
        return 0xFF7FD4A0;
    }

    private static SBSConfig.StashReminderSettings cfg() {
        return ConfigManager.getInstance().get().stashReminder;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    public List<SettingRow> settings() {
        List<SettingRow> rows = new ArrayList<>();
        rows.add(SettingRow.toggle("Stash Reminder", () -> cfg().enabled,
                        () -> { cfg().enabled = !cfg().enabled; save(); })
                .describe("Reads Hypixel's \"You have N items stashed away!\" line and turns it "
                        + "into a reminder. Its chat line has a [Pick up] button that runs "
                        + "/pickupstash when you click it - nothing is picked up on its own. "
                        + "Default: on.")
                .anchor("stash_reminder_enabled"));
        rows.add(SettingRow.intField("Remind From", 1, 10000, () -> cfg().minimumAmount,
                        value -> { cfg().minimumAmount = value; save(); }, " items")
                .describe("Only remind when at least this many items or materials are stashed. "
                        + "Default: 1.")
                .anchor("stash_reminder_minimum"));
        rows.add(SettingRow.rangeSlider("Remind Again After", 0, 120, () -> cfg().cooldownMinutes,
                        value -> { cfg().cooldownMinutes = value; save(); }, "min")
                .describe("Hypixel repeats the stash line on every lobby join. This is the "
                        + "shortest gap between two reminders. Default: 10 min."));
        rows.addAll(AlertChannelRows.forAlert("stash_reminder", "your stash is not empty",
                () -> cfg().notifyChannels,
                value -> { cfg().notifyChannels = value; save(); }));
        rows.add(SettingRow.label("§8The stash wording is not yet confirmed in game."));
        return rows;
    }
}
