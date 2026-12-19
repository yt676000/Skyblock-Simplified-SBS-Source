/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctionalerts;

import sbs.modid.client.core.alert.AlertChannelRows;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.ArrayList;
import java.util.List;

/** AH Outbid and Sold alerts, from the Auction House chat lines. Off by default. */
public final class AuctionAlertsModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public AuctionAlertsModule() {
    }

    @Override
    public String id() {
        return "auction_alerts";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.ECONOMY;
    }

    @Override
    public String displayName() {
        return "AH Outbid & Sold Alerts";
    }

    @Override
    public String description() {
        return "Alerts when you are outbid or an auction sells, with a click to open it";
    }

    @Override
    public int accentColor() {
        return 0xFFFFC14D;
    }

    private static SBSConfig.AuctionAlertSettings cfg() {
        return ConfigManager.getInstance().get().auctionAlerts;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    public List<SettingRow> settings() {
        List<SettingRow> rows = new ArrayList<>();
        rows.add(SettingRow.toggle("AH Outbid & Sold Alerts", () -> cfg().enabled,
                        () -> { cfg().enabled = !cfg().enabled; save(); })
                .describe("Reads the [Auction] lines in chat. The alert's chat line has a button "
                        + "that opens the auction (the same command Hypixel puts on its own line, "
                        + "or /ah), where you collect the coins or re-bid. Default: off.")
                .anchor("auction_alerts_enabled"));
        rows.add(SettingRow.toggle("When Outbid", () -> cfg().outbid,
                        () -> { cfg().outbid = !cfg().outbid; save(); })
                .describe("Alert when someone outbids you. Default: on."));
        rows.add(SettingRow.toggle("When Sold", () -> cfg().sold,
                        () -> { cfg().sold = !cfg().sold; save(); })
                .describe("Alert when one of your auctions sells. Default: on."));
        rows.addAll(AlertChannelRows.forAlert("auction_alerts", "an auction event",
                () -> cfg().notifyChannels,
                value -> { cfg().notifyChannels = value; save(); }));
        rows.add(SettingRow.label("§8The outbid wording is not yet confirmed in game."));
        return rows;
    }
}
