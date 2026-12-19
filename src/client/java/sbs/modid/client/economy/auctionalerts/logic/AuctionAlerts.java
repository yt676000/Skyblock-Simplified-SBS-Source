/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctionalerts.logic;

import net.minecraft.network.chat.Component;
import sbs.modid.client.core.alert.Alerts;
import sbs.modid.client.core.alert.ClickableAlert;
import sbs.modid.client.core.audio.SbsAudio;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;

/**
 * An alert when the player is outbid or one of their auctions sells, with a click that opens it.
 *
 * <p>The click reuses the command Hypixel itself puts on the line (normally {@code /viewauction
 * <id>}, where the coins or the item are collected); when the line carries none it falls back to
 * {@code /ah}. Nothing is run without the player clicking.
 */
public final class AuctionAlerts {

    private static final AuctionAlerts INSTANCE = new AuctionAlerts();

    private AuctionAlerts() {
    }

    public static AuctionAlerts getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.AuctionAlertSettings cfg() {
        return ConfigManager.getInstance().get().auctionAlerts;
    }

    public void onChat(String plain, Component message) {
        SBSConfig.AuctionAlertSettings cfg = cfg();
        if (!cfg.enabled) {
            return;
        }
        AuctionAlertChat.Event event = AuctionAlertChat.parse(plain);
        if (event == null) {
            return;
        }
        String command = ClickableAlert.runCommandIn(message);
        if (command == null) {
            command = "/ah";
        }
        if (event.kind() == AuctionAlertChat.Kind.OUTBID) {
            if (!cfg.outbid) {
                return;
            }
            ClickableAlert.send("auction_alerts",
                    new Alerts.Alert("Outbid", event.player() + " outbid you by " + event.amount()
                            + " coins on " + event.item(), SbsAudio.Tone.ALARM, null),
                    cfg.notifyChannels, command, "Open");
        } else {
            if (!cfg.sold) {
                return;
            }
            ClickableAlert.send("auction_alerts",
                    new Alerts.Alert("Auction sold", event.item() + " sold for " + event.amount()
                            + " coins", SbsAudio.Tone.CHIME, null),
                    cfg.notifyChannels, command, "Collect");
        }
    }
}
