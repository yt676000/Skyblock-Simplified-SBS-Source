/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.skyblockmenu;

import net.minecraft.client.Minecraft;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.ModuleSubgroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.helper.skyblockmenu.logic.MenuButtons;
import sbs.modid.client.helper.skyblockmenu.model.MenuButton;
import sbs.modid.client.helper.skyblockmenu.ui.MenuButtonsScreen;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.List;

/**
 * SkyBlock Menu Buttons: the player's own shortcut buttons on the empty slots of Hypixel's
 * {@code SkyBlock Menu} - an icon, a name and one command each. The Chocolate Factory button is the
 * first of them. Why a click that sends a command is allowed is written on
 * {@code ui/MenuButtonDecorator}.
 *
 * <p>Self-registered via {@code META-INF/services/sbs.modid.client.core.module.SbsModule}.
 */
public final class SkyBlockMenuButtonsModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public SkyBlockMenuButtonsModule() {
    }

    @Override
    public String id() {
        return "skyblock_menu_buttons";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.INVENTORY_ITEMS;
    }

    @Override
    public ModuleSubgroup subgroup() {
        return ModuleSubgroup.MENUS;
    }

    @Override
    public String displayName() {
        return "SkyBlock Menu Buttons";
    }

    @Override
    public String description() {
        return "Your own shortcut buttons on the empty slots of the SkyBlock Menu";
    }

    @Override
    public int accentColor() {
        return 0xFF8FD14D;
    }

    private static SBSConfig.SkyBlockMenuButtonsSettings cfg() {
        return ConfigManager.getInstance().get().skyblockMenuButtons;
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("SkyBlock Menu Buttons", () -> cfg().enabled,
                                () -> {
                                    cfg().enabled = !cfg().enabled;
                                    ConfigManager.getInstance().save();
                                })
                        .describe("Draws your buttons on the empty slots of the SkyBlock Menu. A "
                                + "click sends that button's command once, just as typing it would; "
                                + "nothing is ever sent without your click. If Hypixel puts its own "
                                + "item on a slot, your button there steps aside. Default: on.")
                        .anchor("skyblock_menu_buttons"),
                SettingRow.button("Edit Buttons", () -> Minecraft.getInstance().setScreenAndShow(
                                new MenuButtonsScreen(Minecraft.getInstance().gui.screen())))
                        .describe("Opens the editor: a map of the SkyBlock Menu with Hypixel's own "
                                + "slots greyed out. Click an empty slot to add a button, drag a "
                                + "button to another slot to move it, or add one "
                                + "of the presets (Chocolate Factory, Pets, Bazaar, Storage, Warp "
                                + "Garden, Craft) with one click.")
                        .anchor("skyblock_menu_buttons_edit"),
                SettingRow.toggle("Clear Background", () -> cfg().clearBackground,
                                () -> {
                                    cfg().clearBackground = !cfg().clearBackground;
                                    ConfigManager.getInstance().save();
                                })
                        .disabledWhile(() -> !cfg().enabled, "Switch on SkyBlock Menu Buttons first")
                        .describe("Draws only the icon of your buttons, without the grey tile, the "
                                + "frame and the glass pane behind it. Default: off.")
                        .anchor("skyblock_menu_buttons_clear"),
                SettingRow.label("§8Buttons stay on this computer: they are never part of Share Settings"),
                SettingRow.label(summary()));
    }

    /** One line on what is configured, as of page build. */
    private static String summary() {
        List<MenuButton> buttons = cfg().buttons;
        if (buttons == null || buttons.isEmpty()) {
            return "No buttons yet";
        }
        int drawn = 0;
        for (MenuButton button : buttons) {
            if (button != null && button.enabled && MenuButtons.isFreeSlot(button.slot)
                    && !MenuButtons.sanitiseCommand(button.command()).isEmpty()) {
                drawn++;
            }
        }
        return buttons.size() + " button(s), " + drawn + " shown";
    }
}
