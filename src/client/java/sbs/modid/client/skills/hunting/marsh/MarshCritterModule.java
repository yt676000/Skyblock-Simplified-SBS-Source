/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.hunting.marsh;

import net.minecraft.client.Minecraft;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.ModuleSubgroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.skills.hunting.marsh.logic.InvisibugTracker;
import sbs.modid.client.skills.hunting.marsh.render.MarshCritterHighlight;
import sbs.modid.client.ui.settings.SettingRow;
import sbs.modid.client.ui.theme.ThemeColorPickerScreen;

import java.util.List;
import java.util.function.Consumer;

/**
 * Marsh Critters module (Skills, Hunting): the critters of Moonglade Marsh that are hard to spot and
 * carry no nametag. See {@code docs/features/marsh-critters.md}. Self-registered via
 * {@code META-INF/services/sbs.modid.client.core.module.SbsModule}.
 */
public final class MarshCritterModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public MarshCritterModule() {
    }

    @Override
    public String id() {
        return "marsh_critters";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.SKILLS;
    }

    @Override
    public ModuleSubgroup subgroup() {
        return ModuleSubgroup.HUNTING;
    }

    @Override
    public String displayName() {
        return "Marsh Critters";
    }

    @Override
    public String description() {
        return "Boxes the Hideonleafs you can see in Moonglade Marsh, and the Invisibugs right next to you";
    }

    @Override
    public int accentColor() {
        return 0xFF7CFF6B;
    }

    private static SBSConfig.MarshCritterSettings cfg() {
        return ConfigManager.getInstance().get().marshCritters;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.label("§8Nothing is looked for or drawn outside Moonglade Marsh"),
                SettingRow.toggle("Name Over The Box", () -> cfg().showLabel,
                                () -> { cfg().showLabel = !cfg().showLabel; save(); })
                        .anchor("marsh_critters_label")
                        .describe("The name of the critter over its box. On by default."),
                SettingRow.toggle("Pointer Line", () -> cfg().showTracer,
                                () -> { cfg().showTracer = !cfg().showTracer; save(); })
                        .anchor("marsh_critters_tracer")
                        .describe("A line from your crosshair to the critter. Off by default."),

                SettingRow.label("§8—— Hideonleaf ——"),
                SettingRow.toggle("Hideonleaf Highlight", () -> cfg().hideonleaf,
                                () -> { cfg().hideonleaf = !cfg().hideonleaf; save(); })
                        .anchor("marsh_critters_hideonleaf")
                        .describe("Boxes the Hideonleafs you have a clear line to. One you have not "
                                + "seen yet is never shown behind a wall. Off by default."),
                SettingRow.rangeSlider("Hideonleaf Range", 8, 64, () -> cfg().hideonleafRange,
                                value -> { cfg().hideonleafRange = value; save(); }, " blocks")
                        .anchor("marsh_critters_hideonleaf_range")
                        .describe("How far away a Hideonleaf is boxed. Default: 48 blocks."),
                SettingRow.rangeSlider("Remember Seen Hideonleafs", 0, 60,
                                () -> cfg().hideonleafRememberSeconds,
                                value -> { cfg().hideonleafRememberSeconds = value; save(); }, "s")
                        .anchor("marsh_critters_hideonleaf_remember")
                        .describe("How long one you have seen stays marked after it went out of "
                                + "sight, with a thinner, fainter box that also shows behind walls. "
                                + "One caught near you loses its box at once. 0 switches it off. "
                                + "Default: 7 seconds."),
                SettingRow.color("Hideonleaf Colour", () -> cfg().hideonleafColorHex,
                                () -> 0xFF000000 | MarshCritterHighlight.DEFAULT_HIDEONLEAF_COLOR,
                                () -> openPicker("Hideonleaf", cfg().hideonleafColorHex,
                                        hex -> cfg().hideonleafColorHex = hex))
                        .anchor("marsh_critters_hideonleaf_color")
                        .describe("The colour of the box, the name and the line. Default: green."),

                SettingRow.label("§8—— Invisibug ——"),
                SettingRow.toggle("Invisibug Highlight", () -> cfg().invisibug,
                                () -> { cfg().invisibug = !cfg().invisibug; save(); })
                        .anchor("marsh_critters_invisibug")
                        .describe("Boxes an Invisibug close to you, found by the crit particles it "
                                + "flies in circles with. It takes about a second of watching, needs "
                                + "a clear line of sight, and nothing is remembered. The server "
                                + "rules do not say whether marking a nearly invisible mob is "
                                + "allowed, so decide for yourself. Off by default."),
                SettingRow.rangeSlider("Invisibug Range", InvisibugTracker.MIN_RANGE,
                                InvisibugTracker.MAX_RANGE, () -> cfg().invisibugRange,
                                value -> { cfg().invisibugRange = value; save(); }, " blocks")
                        .anchor("marsh_critters_invisibug_range")
                        .describe("How close an Invisibug has to be. Default: 10 blocks."),
                SettingRow.color("Invisibug Colour", () -> cfg().invisibugColorHex,
                                () -> 0xFF000000 | MarshCritterHighlight.DEFAULT_INVISIBUG_COLOR,
                                () -> openPicker("Invisibug", cfg().invisibugColorHex,
                                        hex -> cfg().invisibugColorHex = hex))
                        .anchor("marsh_critters_invisibug_color")
                        .describe("The colour of the box, the name and the line. Default: yellow."));
    }

    private static void openPicker(String name, String current, Consumer<String> setter) {
        Minecraft.getInstance().setScreenAndShow(new ThemeColorPickerScreen(
                "Marsh Critters  •  " + name, current,
                hex -> { setter.accept(hex == null ? "" : hex); save(); },
                GuiStateManager.getInstance().getCurrentScreen()));
    }
}
