/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.splits;

import net.minecraft.client.Minecraft;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.ui.hud.edit.model.HudElement;
import sbs.modid.client.ui.hud.edit.ui.HudEditorScreen;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.List;

/** Dungeon Splits (Dungeons): section times for every floor, compared with your fastest run. */
public final class DungeonSplitsModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public DungeonSplitsModule() {
    }

    @Override
    public String id() {
        return "dungeon_splits";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.DUNGEONS;
    }

    @Override
    public String displayName() {
        return "Dungeon Splits";
    }

    @Override
    public String description() {
        return "Times each part of a run on every floor and compares it with your fastest run";
    }

    @Override
    public int accentColor() {
        return 0xFF55FF55;
    }

    private static SBSConfig.DungeonSplitsSettings cfg() {
        return ConfigManager.getInstance().get().dungeonSplits;
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("Dungeon Splits", () -> cfg().enabled,
                        () -> { cfg().enabled = !cfg().enabled; ConfigManager.getInstance().save(); })
                        .describe("A card with one row per part of the run: blood door, blood room, portal "
                                + "and the parts of the floor's boss, from the Entrance to M7."),
                SettingRow.label("Green and red: time won or lost in that part against your fastest run"),
                SettingRow.label("§8The fastest run is kept per floor and profile, from the first run you finish"),
                SettingRow.label("§8On floor 7 this card takes the place of the Boss Phase Timer card"),
                SettingRow.button("Edit Splits GUI", () -> Minecraft.getInstance().setScreenAndShow(
                        new HudEditorScreen(new HudElement[] {HudElement.DUNGEON_SPLITS}, "Edit Splits GUI")))
                        .describe("Opens the editor where you drag the splits card anywhere on the screen "
                                + "and scale it."));
    }
}
