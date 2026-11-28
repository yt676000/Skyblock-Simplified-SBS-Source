/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What one auction is, read from the "BIN Auction View" / "Auction View" menu: the item's lore
 * (Hypixel appends the listing lines under it) plus the buy/bid button's lore. Pure: stripped
 * lines in, a record out.
 *
 * <p>Verified wording (sold BIN, screenshot 2026-11-27): {@code Seller:}, {@code Buyer:},
 * {@code Sold for: N coins}, {@code Status: Sold!}. {@code Buy it now:}, {@code Starting bid:},
 * {@code Top bid:}, {@code Bids:} and {@code Ends in:} are the Manage Auctions wording
 * ({@link OwnAuctionsValue}); that they read the same in the view menu, and the button's
 * {@code Price:} / {@code New bid:} lines, are unverified.
 */
public final class AuctionViewInfo {

    private static final Pattern COINS = Pattern.compile("([0-9][0-9,]*)(?:\\.[0-9]+)? coins");
    private static final Pattern BIDS = Pattern.compile("^Bids: ([0-9,]+) bids?");

    /** Auction kind: Buy It Now, or a normal bid auction. */
    public enum Kind { BIN, AUCTION }

    /**
     * One parsed listing. Coin fields are -1 when the lore did not say; strings are null.
     *
     * @param price what the item costs (or went for): sold-for, buy-it-now, top bid, starting bid,
     *              or the button's price, first one found
     * @param priceLabel the lore label the price came from, e.g. "Buy it now"
     * @param timeLeft the "Ends in:" text, or null
     * @param status "Sold!" / "Expired!" etc., or null while the auction runs
     * @param nextBid the bid button's "New bid:" amount, or -1
     * @param bids the bid count, 0 for "No bids", -1 unknown
     */
    public record Info(Kind kind, String seller, String buyer, long price, String priceLabel,
                       String timeLeft, String status, long nextBid, int bids) {
    }

    private AuctionViewInfo() {
    }

    /** Whether a menu title is a single-auction view. */
    public static boolean isAuctionView(String title) {
        if (title == null) {
            return false;
        }
        String t = title.trim();
        return t.equals("BIN Auction View") || t.equals("Auction View");
    }

    /** Reads one listing. Never null; a menu with no listing lines gives an Info of unknowns. */
    public static Info parse(String title, List<String> itemLore, List<String> buttonLore) {
        String seller = null;
        String buyer = null;
        String status = null;
        String timeLeft = null;
        long soldFor = -1;
        long bin = -1;
        long top = -1;
        long starting = -1;
        long buttonPrice = -1;
        long nextBid = -1;
        int bids = -1;
        for (String raw : itemLore) {
            String line = raw.trim();
            if (line.startsWith("Seller: ")) {
                seller = line.substring(8).trim();
            } else if (line.startsWith("Buyer: ")) {
                buyer = line.substring(7).trim();
            } else if (line.startsWith("Bidder: ")) {
                buyer = line.substring(8).trim();
            } else if (line.startsWith("Status: ")) {
                status = line.substring(8).trim();
            } else if (line.startsWith("Ends in: ")) {
                timeLeft = line.substring(9).trim();
            } else if (line.startsWith("Sold for: ")) {
                soldFor = coins(line);
            } else if (line.startsWith("Buy it now: ")) {
                bin = coins(line);
            } else if (line.startsWith("Top bid: ")) {
                top = coins(line);
            } else if (line.startsWith("Starting bid: ")) {
                starting = coins(line);
            } else if (line.startsWith("No bids")) {
                bids = 0;
            } else {
                Matcher m = BIDS.matcher(line);
                if (m.find()) {
                    bids = (int) Math.min(Integer.MAX_VALUE, parseLong(m.group(1)));
                }
            }
        }
        for (String raw : buttonLore) {
            String line = raw.trim();
            if (line.startsWith("New bid: ")) {
                nextBid = coins(line);
            } else if (line.startsWith("Price: ")) {
                buttonPrice = coins(line);
            }
        }

        Kind kind;
        if (title != null && title.trim().startsWith("BIN")) {
            kind = Kind.BIN;
        } else if (bin >= 0) {
            kind = Kind.BIN;
        } else {
            kind = Kind.AUCTION;
        }

        long price;
        String label;
        if (soldFor >= 0) {
            price = soldFor;
            label = "Sold for";
        } else if (bin >= 0) {
            price = bin;
            label = "Buy it now";
        } else if (top >= 0) {
            price = top;
            label = "Top bid";
        } else if (starting >= 0) {
            price = starting;
            label = "Starting bid";
        } else if (buttonPrice >= 0) {
            price = buttonPrice;
            label = "Price";
        } else {
            price = -1;
            label = null;
        }
        return new Info(kind, seller, buyer, price, label, timeLeft, status, nextBid, bids);
    }

    /** Price minus value as a percentage of value, or NaN when either side is unknown. */
    public static double diffPercent(long price, long value) {
        if (price < 0 || value <= 0) {
            return Double.NaN;
        }
        return (price - value) * 100.0 / value;
    }

    /** "[MVP+] Name" becomes "Name"; a name without a rank is returned trimmed. Null stays null. */
    public static String stripRank(String player) {
        if (player == null) {
            return null;
        }
        return player.replaceFirst("^\\s*\\[[^\\]]*\\]\\s*", "").trim();
    }

    /** Where a price sits against a reference value. */
    public enum Versus { BELOW, AT, ABOVE, UNKNOWN }

    /**
     * Price against reference. Within half a percent (or 1 coin) counts as AT: the listing is
     * usually the lowest BIN itself, and "0 below" says nothing.
     */
    public static Versus versus(long price, long reference) {
        if (price < 0 || reference <= 0) {
            return Versus.UNKNOWN;
        }
        long diff = price - reference;
        if (Math.abs(diff) <= Math.max(1, reference / 200)) {
            return Versus.AT;
        }
        return diff < 0 ? Versus.BELOW : Versus.ABOVE;
    }

    private static long coins(String line) {
        Matcher m = COINS.matcher(line);
        return m.find() ? parseLong(m.group(1)) : -1;
    }

    private static long parseLong(String digits) {
        try {
            return Long.parseLong(digits.replace(",", ""));
        } catch (NumberFormatException tooLong) {
            return -1;
        }
    }
}
