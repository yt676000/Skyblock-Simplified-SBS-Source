/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.ahflipprofit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipProfitTracker;
import sbs.modid.client.ui.hud.edit.model.HudElement;
import sbs.modid.client.ui.hud.edit.ui.HudEditorScreen;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.List;

/**
 * AH Flip Profit Tracker (Economy): what each Auction House flip actually earned - the coins
 * collected for a sale, less what the item was bought for and the listing fees. Self-registered via
 * {@code META-INF/services/sbs.modid.client.core.module.SbsModule}.
 *
 * <p>Display only: it reads the player's own Auction House chat lines and never clicks, opens, bids
 * or sends anything. Only item names and coin amounts are stored.
 */
public final class AhFlipProfitModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public AhFlipProfitModule() {
    }

    @Override
    public String id() {
        return "ah_flip_profit";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.ECONOMY;
    }

    @Override
    public String displayName() {
        return "AH Flip Profit Tracker";
    }

    @Override
    public String description() {
        return "What your Auction House flips really earned: sale minus buy price and fees";
    }

    @Override
    public int accentColor() {
        return 0xFFE8B23A;
    }

    private static SBSConfig.AhFlipProfitSettings cfg() {
        return ConfigManager.getInstance().get().ahFlipProfit;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("AH Flip Profit Tracker", () -> cfg().enabled,
                        () -> { cfg().enabled = !cfg().enabled; save(); })
                        .describe("Matches every item you sell on the Auction House to what you paid for it "
                                + "(a BIN purchase, or your winning bid) and books the profit: coins collected, "
                                + "less the price paid, less the listing fees - including fees lost on "
                                + "listings that expired or were cancelled. The oldest buy of the same item "
                                + "sells first. Reads chat; sends nothing. On by default."),

                SettingRow.label("— Card —"),
                SettingRow.toggle("AH Flip Profit Card", () -> cfg().card,
                        () -> { cfg().card = !cfg().card; save(); })
                        .describe("Session profit, flips sold, profit per flip, best flip, coins tied up in "
                                + "unsold buys and the all-time total. Appears once you buy or sell "
                                + "something this session. On by default."),
                SettingRow.toggle("Always Show Card", () -> cfg().showAlways,
                        () -> { cfg().showAlways = !cfg().showAlways; save(); })
                        .describe("Shows the card before the session has a buy or a sale too. Off by default."),
                SettingRow.button("Move / Resize Card", () -> open(new HudEditorScreen(
                        new HudElement[] {HudElement.AH_FLIP_PROFIT}, "Edit AH Flip Profit Card")))
                        .describe("Opens the editor where you drag the card and scale it."),

                SettingRow.label("— Data —"),
                SettingRow.button("Reset Session", () -> AhFlipProfitTracker.getInstance().resetSession())
                        .describe("Starts the session total from zero. Stored flips, unsold buys and the "
                                + "all-time total are kept."),
                SettingRow.button("Forget Unsold Buys", () -> AhFlipProfitTracker.getInstance().clearOpen())
                        .describe("Drops every remembered unsold buy and live listing - for items you "
                                + "kept, used or sold another way. Sold flips and totals are kept."),
                SettingRow.button("Reset History & Totals", AhFlipProfitModule::confirmReset)
                        .describe("Deletes this profile's stored flips, unsold buys and totals. Asks first."));
    }

    private static Screen current() {
        return sbs.modid.client.core.api.GuiStateManager.getInstance().getCurrentScreen();
    }

    /** History and totals; asks first. Returns to the screen it was opened from either way. */
    public static void confirmReset() {
        Screen back = current();
        open(new ConfirmScreen(yes -> {
            if (yes) {
                AhFlipProfitTracker.getInstance().resetAll();
            }
            Minecraft.getInstance().setScreenAndShow(back);
        }, Component.literal("Reset AH flip profit history?"),
                Component.literal("Every stored flip, unsold buy and the all-time total of this profile are "
                        + "deleted. This cannot be undone.")));
    }

    private static void open(Screen screen) {
        Minecraft.getInstance().setScreenAndShow(screen);
    }
}
