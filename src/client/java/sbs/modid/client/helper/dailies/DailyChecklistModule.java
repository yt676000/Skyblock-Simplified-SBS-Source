/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.ui.hud.edit.model.HudElement;
import sbs.modid.client.ui.hud.edit.ui.HudEditorScreen;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Daily Checklist (Quality of Life): a HUD card listing the dailies still open today - Crimson Isle
 * faction quests, Puzzler, Fetchur, a Rift visit and open Bingo goals - stored per profile and reset at
 * the daily reset. Off by default. See {@code docs/features/daily-checklist.md}.
 * Self-registered via {@code META-INF/services/sbs.modid.client.core.module.SbsModule}.
 */
public final class DailyChecklistModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public DailyChecklistModule() {
    }

    @Override
    public String id() {
        return "daily_checklist";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.QUALITY_OF_LIFE;
    }

    @Override
    public String displayName() {
        return "Daily Checklist";
    }

    @Override
    public String description() {
        return "A card with the dailies you still have open today";
    }

    @Override
    public int accentColor() {
        return 0xFF55D6BE;
    }

    private static SBSConfig.DailyChecklistSettings cfg() {
        return ConfigManager.getInstance().get().dailyChecklist;
    }

    private static SettingRow toggle(String label, Predicate<SBSConfig.DailyChecklistSettings> get,
                                     Consumer<SBSConfig.DailyChecklistSettings> flip, String help) {
        return SettingRow.toggle(label, () -> get.test(cfg()), () -> {
            flip.accept(cfg());
            ConfigManager.getInstance().save();
        }).describe(help);
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                toggle("Daily Checklist", c -> c.enabled, c -> c.enabled = !c.enabled,
                        "Shows a card with the dailies you still have open today. It reads the tab list "
                                + "(Puzzler, Fetchur, Crimson Isle faction quests), where you have been "
                                + "(the Rift) and your Bingo card, and remembers it per profile until the "
                                + "daily reset at midnight US Eastern time. Default: off."),
                SettingRow.label("Done-detection away from the tab is not verified in game yet"),
                toggle("Hide Finished", c -> c.hideDone, c -> c.hideDone = !c.hideDone,
                        "Leaves finished dailies off the card instead of showing them dimmed as done. "
                                + "Default: off."),
                toggle("Crimson Quests", c -> c.showCrimson, c -> c.showCrimson = !c.showCrimson,
                        "The five Crimson Isle faction quests, as done out of 5. Read from the tab on "
                                + "the Crimson Isle. Default: on."),
                toggle("Puzzler", c -> c.showPuzzler, c -> c.showPuzzler = !c.showPuzzler,
                        "The Puzzler's daily puzzle in the Dwarven Mines. Default: on."),
                toggle("Fetchur", c -> c.showFetchur, c -> c.showFetchur = !c.showFetchur,
                        "Fetchur's daily item in the Dwarven Mines. Default: on."),
                toggle("Rift Visit", c -> c.showRift, c -> c.showRift = !c.showRift,
                        "Whether you have been in the Rift today. Default: on."),
                toggle("Bingo Goals", c -> c.showBingo, c -> c.showBingo = !c.showBingo,
                        "Open goals on your Bingo card, on a Bingo profile once the Bingo Card menu has "
                                + "been opened. Default: on."),
                SettingRow.button("Move / Resize Card", () -> net.minecraft.client.Minecraft.getInstance()
                                .setScreenAndShow(new HudEditorScreen(
                                        new HudElement[] {HudElement.DAILY_CHECKLIST}, "Edit Daily Checklist")))
                        .describe("Opens the editor where you drag the checklist anywhere on the screen "
                                + "and scale it."));
    }
}
