/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctionalerts.logic;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The two Auction House lines worth an alert, colour-stripped:
 * <pre>
 * [Auction] Buyer bought Sharp Flower of Truth for 3,352,020 coins CLICK
 * [Auction] Bidder outbid you by 50,000 coins for Hyperion CLICK
 * </pre>
 * The sold line is captured in real logs (see {@code AhFlipChat}); the outbid line is from memory of
 * the game and <b>not yet captured in an SBS log (unverified)</b>. Kept free of Minecraft so the unit
 * test can run it.
 */
public final class AuctionAlertChat {

    /** One recognised line. {@code amount} is the sale price, or by how much the bid was beaten. */
    public record Event(Kind kind, String player, String item, String amount) {
    }

    public enum Kind { SOLD, OUTBID }

    public static final String[] LITERALS = {"[Auction] "};

    private static final String RANKED = "(?:\\[[^\\]]+\\] )?([A-Za-z0-9_]{1,16})";
    private static final String COINS = "([0-9][0-9,]*(?:\\.[0-9]+)?[kKmMbB]?) coins";

    private static final Pattern SOLD = Pattern.compile(
            "^\\[Auction\\] " + RANKED + " bought (.+) for " + COINS + "(?: CLICK)?$");
    private static final Pattern OUTBID = Pattern.compile(
            "^\\[Auction\\] " + RANKED + " outbid you by " + COINS + " for (.+?)(?: CLICK)?$");

    private AuctionAlertChat() {
    }

    /** The event on one colour-stripped line, or {@code null}. */
    public static Event parse(String plain) {
        if (plain == null || !plain.startsWith("[Auction] ")) {
            return null;
        }
        String line = plain.strip();
        Matcher m = OUTBID.matcher(line);
        if (m.matches()) {
            return new Event(Kind.OUTBID, m.group(1), m.group(3), m.group(2));
        }
        m = SOLD.matcher(line);
        if (m.matches()) {
            return new Event(Kind.SOLD, m.group(1), m.group(2), m.group(3));
        }
        return null;
    }
}
