/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.relics;

import net.minecraft.client.Minecraft;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.ModuleSubgroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.core.render.OverlayColor;
import sbs.modid.client.helper.relics.logic.SpiderRelicStore;
import sbs.modid.client.helper.relics.logic.SpiderRelics;
import sbs.modid.client.ui.settings.SettingRow;
import sbs.modid.client.ui.theme.ThemeColorPickerScreen;

import java.util.List;

/** Spider's Den Relics: markers for the 28 relics, with what is found remembered per profile. */
public final class SpiderRelicsModule implements SbsModule {

    @Override
    public String id() {
        return "spider_relics";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.QUALITY_OF_LIFE;
    }

    @Override
    public ModuleSubgroup subgroup() {
        return ModuleSubgroup.NAVIGATION;
    }

    @Override
    public String displayName() {
        return "Spider's Den Relics";
    }

    @Override
    public String description() {
        return "Marks the 28 relics of the Spider's Den, the way in and what you need";
    }

    @Override
    public int accentColor() {
        return 0xFFC98A4B;
    }

    private static SBSConfig.SpiderRelicSettings cfg() {
        return ConfigManager.getInstance().get().spiderRelics;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("Spider's Den Relics", () -> cfg().enabled,
                        () -> { cfg().enabled = !cfg().enabled; save(); })
                        .describe("Marks the relics hidden in the Spider's Den that you have not found yet. "
                                + "Only there. Default: off."),
                SettingRow.toggle("Show Hints", () -> cfg().showHints,
                        () -> { cfg().showHints = !cfg().showHints; save(); })
                        .describe("For the nearest relic within 40 blocks: how to reach it, the item it "
                                + "takes and a yellow box at the way in. Default: on."),
                SettingRow.toggle("Show Distance", () -> cfg().showDistance,
                        () -> { cfg().showDistance = !cfg().showDistance; save(); })
                        .describe("Puts the distance behind each label. Default: on."),
                SettingRow.toggle("Show Found", () -> cfg().showFound,
                        () -> { cfg().showFound = !cfg().showFound; save(); })
                        .describe("Keeps found relics on screen, greyed out. Default: off."),
                SettingRow.toggle("Through Walls", () -> cfg().throughWalls,
                        () -> { cfg().throughWalls = !cfg().throughWalls; save(); })
                        .describe("Keeps the markers of these listed places visible with terrain in the "
                                + "way. Default: on."),
                SettingRow.color("Relic Colour", () -> cfg().colorHex,
                        () -> 0xFF000000 | OverlayColor.CYAN.rgb(),
                        () -> Minecraft.getInstance().setScreenAndShow(new ThemeColorPickerScreen(
                                "Spider's Den Relics", cfg().colorHex,
                                hex -> { cfg().colorHex = hex == null ? "" : hex; save(); },
                                GuiStateManager.getInstance().getCurrentScreen())))
                        .describe("The colour of the markers. Default: cyan."),
                SettingRow.label("§8Found on this profile: " + SpiderRelicStore.getInstance().count() + " of "
                        + SpiderRelics.all().size()),
                SettingRow.label("§8Clicking a relic marks it. The places are from the community wiki."),
                SettingRow.button("Mark Nearest Relic", SpiderRelics::toggleNearest)
                        .describe("Marks the relic within " + SpiderRelics.MARK_RADIUS + " blocks of you as "
                                + "found, or as not found when it already was."),
                SettingRow.button("Forget Found Relics", () -> SpiderRelicStore.getInstance().reset())
                        .describe("Marks all 28 as not found on this profile."));
    }
}
