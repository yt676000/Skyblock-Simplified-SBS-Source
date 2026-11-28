/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.ahflipprofit.logic;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Auction House chat lines the AH Flip Profit Tracker reads, turned into typed events. Pure: one
 * colour-stripped line in, at most one event out, {@code null} for anything else.
 *
 * <p>Every shape below was taken from the play instance's chat log (about 400 purchase and 340 sale
 * lines, 2026-07 to 2026-11), player names replaced:
 * <pre>
 * You purchased ⚚ Ancient Shadow Assassin Chestplate ✪✪✪✪✪ for 32,670,000 coins!
 * Bid of 41,000,000 coins placed for Ancient Superior Dragon Leggings ✪✪✪✪✪!
 * You claimed Ancient Superior Dragon Leggings ✪✪✪✪✪ from [MVP+] Seller's auction!
 * [MVP+] Player created a BIN auction for Blooming Vanquished Glowstone Gauntlet ✪✪✪✪✪ at 2,289,816 coins!
 * [Auction] Buyer bought Sharp Flower of Truth for 3,352,020 coins CLICK
 * You collected 3,318,500 coins from selling Sharp Flower of Truth to [VIP] Buyer in an auction!
 * You claimed Zombie Mask back from your expired auction!
 * [MVP+] Player cancelled an auction for Golden Gift!
 * </pre>
 * The "created" and "cancelled" lines name the player themself; Hypixel sends them only about the
 * player's own auctions, so the name is skipped rather than checked. A stack prefix {@code 64x } is
 * accepted on the purchase and sale lines although none has been recorded yet (unverified).
 */
public final class AhFlipChat {

    /** One recognised line. */
    public sealed interface Event permits Purchased, BidPlaced, ClaimedWon, Listed, SoldGross, Collected,
            Unlisted {
    }

    /** A BIN bought: {@code price} is what was paid for the whole stack. */
    public record Purchased(String name, int count, long price) implements Event {
    }

    /** The player's own bid on an auction. */
    public record BidPlaced(String name, long amount) implements Event {
    }

    /** An item claimed from another player's auction: a BIN already bought, or a won bid. */
    public record ClaimedWon(String name) implements Event {
    }

    /** The player listed an item; {@code price} is the BIN or starting price. */
    public record Listed(String name, long price) implements Event {
    }

    /** One of the player's auctions sold; {@code price} is the gross price the buyer paid. */
    public record SoldGross(String name, long price) implements Event {
    }

    /** Coins collected for a sold auction, after the claim tax. */
    public record Collected(String name, int count, long amount) implements Event {
    }

    /** A listing ended without a sale: expired and taken back, or cancelled. */
    public record Unlisted(String name) implements Event {
    }

    private static final String RANKED = "(?:\\[[^\\]]+\\] )?[A-Za-z0-9_]{1,16}";
    /** {@code 32,670,000} as Hypixel writes it, or {@code 18M} / {@code 3.6M} once shortened in chat. */
    private static final String COINS = "([0-9][0-9,]*(?:\\.[0-9]+)?[kKmMbB]?) coins";

    private static final Pattern PURCHASED = Pattern.compile("^You purchased (?:([0-9]+)x )?(.+) for " + COINS + "!$");
    private static final Pattern BID = Pattern.compile("^Bid of " + COINS + " placed for (.+)!$");
    private static final Pattern CLAIMED = Pattern.compile("^You claimed (.+) from " + RANKED + "'s auction!$");
    private static final Pattern LISTED = Pattern.compile("^" + RANKED + " created an? (?:BIN )?auction for (.+) at "
            + COINS + "!$");
    private static final Pattern SOLD = Pattern.compile("^\\[Auction\\] " + RANKED + " bought (.+) for " + COINS
            + "(?: CLICK)?$");
    private static final Pattern COLLECTED = Pattern.compile("^You collected " + COINS + " from selling (?:([0-9]+)x )?(.+) to "
            // Buyer: two recorded lines carry digits glued to the name ("Name_7,521").
            + "(?:\\[[^\\]]+\\] )?\\S+ in an auction!$");
    private static final Pattern EXPIRED = Pattern.compile("^You claimed (.+) back from your expired auction!$");
    private static final Pattern CANCELLED = Pattern.compile("^" + RANKED + " cancelled an auction for (.+)!$");

    private AhFlipChat() {
    }

    /** Cheap literal test before any regex; the chat prefilter uses the same literals. */
    public static final String[] LITERALS = {"You purchased ", "Bid of ", "You claimed ", " auction for ",
        "[Auction] ", "You collected "};

    /** The event for one colour-stripped line, or {@code null}. */
    public static Event parse(String plain) {
        if (plain == null || plain.isEmpty()) {
            return null;
        }
        String line = plain.strip();
        Matcher m;
        if (line.startsWith("You purchased ") && (m = PURCHASED.matcher(line)).matches()) {
            return new Purchased(clean(m.group(2)), count(m.group(1)), coins(m.group(3)));
        }
        if (line.startsWith("Bid of ") && (m = BID.matcher(line)).matches()) {
            return new BidPlaced(clean(m.group(2)), coins(m.group(1)));
        }
        if (line.startsWith("You claimed ")) {
            if ((m = EXPIRED.matcher(line)).matches()) {
                return new Unlisted(clean(m.group(1)));
            }
            if ((m = CLAIMED.matcher(line)).matches()) {
                return new ClaimedWon(clean(m.group(1)));
            }
            return null;
        }
        if (line.startsWith("[Auction] ") && (m = SOLD.matcher(line)).matches()) {
            return new SoldGross(clean(m.group(1)), coins(m.group(2)));
        }
        if (line.startsWith("You collected ") && (m = COLLECTED.matcher(line)).matches()) {
            return new Collected(clean(m.group(3)), count(m.group(2)), coins(m.group(1)));
        }
        if (line.contains(" auction for ")) {
            if ((m = LISTED.matcher(line)).matches()) {
                return new Listed(clean(m.group(1)), coins(m.group(2)));
            }
            if ((m = CANCELLED.matcher(line)).matches()) {
                return new Unlisted(clean(m.group(1)));
            }
        }
        return null;
    }

    /**
     * The key two lines about the same item share: the display name without leading glyphs such as
     * {@code ⚚}, without dungeon stars ({@code ✪}, {@code ➊}-{@code ➎}), whitespace collapsed,
     * lower case. {@code [Lvl 100] Silverfish} keeps its level.
     */
    public static String key(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(name.length());
        boolean space = false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '✪' || (c >= '➊' && c <= '➎')) {
                continue;
            }
            if (Character.isWhitespace(c)) {
                space = sb.length() > 0;
                continue;
            }
            if (sb.length() == 0 && !Character.isLetterOrDigit(c) && c != '[') {
                continue;
            }
            if (space) {
                sb.append(' ');
                space = false;
            }
            sb.append(c);
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /** The name as shown: whitespace collapsed, otherwise as Hypixel wrote it. */
    static String clean(String name) {
        return name.strip().replaceAll("\\s+", " ");
    }

    private static int count(String group) {
        if (group == null) {
            return 1;
        }
        try {
            return Math.max(1, Integer.parseInt(group));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    static long coins(String group) {
        String s = group.replace(",", "");
        char last = Character.toLowerCase(s.charAt(s.length() - 1));
        long scale = switch (last) {
            case 'k' -> 1_000L;
            case 'm' -> 1_000_000L;
            case 'b' -> 1_000_000_000L;
            default -> 1L;
        };
        if (scale == 1L) {
            return Long.parseLong(s);
        }
        return new java.math.BigDecimal(s.substring(0, s.length() - 1))
                .multiply(java.math.BigDecimal.valueOf(scale)).longValue();
    }
}
