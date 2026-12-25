/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * When the player's auctions end. The menu only writes {@code Ends in: 13d}, without the hours, so its
 * reading is a span; Hypixel's public auction list has the exact moment, and the two are matched by
 * name and price. Pure.
 */
public final class OwnAuctionTimes {

    private static final Pattern PART = Pattern.compile("([0-9]{1,4})([dhms])");
    /** Between the menu being read and the list being stamped. */
    private static final long LEEWAY_MS = 90_000L;

    /** One listing out of the public list. */
    public record Live(String name, long price, long endsAt) {
    }

    /** One listing as saved. Field names are the file format. */
    public static final class Item {
        public String name = "";
        public String detail = "";
        public long price = -1;
        /** The earliest moment it can end; 0 while nothing is known. */
        public long endsAt;
        /** How much later than {@link #endsAt} it may be; 0 when that is exact. */
        public long slack;
        /** The menu's item as SNBT, or empty. */
        public String stack = "";
    }

    private OwnAuctionTimes() {
    }

    /** Sets the end from the menu's text, {@code 13d} or {@code 05h 59m 16s}. */
    public static void read(Item item, String endsIn, long now) {
        Matcher m = PART.matcher(endsIn == null ? "" : endsIn);
        long left = 0;
        long unit = 0;
        while (m.find()) {
            unit = switch (m.group(2)) {
                case "d" -> 86_400_000L;
                case "h" -> 3_600_000L;
                case "m" -> 60_000L;
                default -> 1_000L;
            };
            left += Long.parseLong(m.group(1)) * unit;
        }
        item.endsAt = unit == 0 ? 0 : now + left;
        item.slack = unit <= 1_000L ? 0 : unit;
    }

    /** Gives each listing the exact end of a known one with its name and price. True when one changed. */
    public static boolean match(List<Item> items, List<Live> known) {
        List<Live> left = new ArrayList<>(known);
        boolean changed = false;
        for (Item item : items) {
            for (int i = 0; i < left.size(); i++) {
                Live live = left.get(i);
                if (fits(item, live)) {
                    left.remove(i);
                    if (item.slack != 0 || item.endsAt == 0) {
                        item.endsAt = live.endsAt();
                        item.slack = 0;
                        changed = true;
                    }
                    break;
                }
            }
        }
        return changed;
    }

    private static boolean fits(Item item, Live live) {
        if (live.price() != item.price || live.endsAt() <= 0 || !live.name().trim().equals(item.name)) {
            return false;
        }
        return item.endsAt == 0 && item.detail.endsWith(" coins")
                || item.endsAt > 0 && live.endsAt() >= item.endsAt - LEEWAY_MS
                && live.endsAt() <= item.endsAt + item.slack + LEEWAY_MS;
    }

    /** The running time for the page; empty for a listing that shows none. */
    public static String text(Item item, long now) {
        if (item.endsAt <= 0) {
            return "";
        }
        long left = item.endsAt - now;
        if (left <= 0) {
            return left + item.slack > 0 ? "Ends soon" : "Ended";
        }
        long s = left / 1000;
        if (item.slack > 0) {
            s = (left + item.slack - 1) / 1000; // the menu rounds down, so 13d stays 13d for up to a day
            return "Ends in: about " + (s >= 86_400 ? s / 86_400 + "d" : s >= 3_600 ? s / 3_600 + "h"
                    : Math.max(1, s / 60) + "m");
        }
        String clock = String.format(Locale.ROOT, "%02dh %02dm %02ds", s / 3_600 % 24, s / 60 % 60, s % 60);
        return "Ends in: " + (s >= 86_400 ? s / 86_400 + "d " : "") + clock;
    }
}
