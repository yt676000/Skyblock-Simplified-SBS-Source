/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.farming.contest;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text parsing for the Jacob medal helper, kept free of game classes so it can be tested.
 *
 * <p>Every shape here is {@code ESTIMATED}: neither Anita's shop lore nor the medal count has been
 * captured. The patterns accept the amount before or after the name ({@code 2x Gold medal},
 * {@code Gold Medal x2}, {@code Gold medals: 2}) and {@link JacobMedals} logs every line it reads,
 * so one visit shows which one Hypixel uses.
 */
public final class MedalText {

    /** Medal tiers, cheapest first. */
    public enum Medal { BRONZE, SILVER, GOLD }

    /** What one shop offer costs. Zero for a currency it does not ask for. */
    public record Cost(int bronze, int silver, int gold, int tickets, long coins) {
        public static final Cost NONE = new Cost(0, 0, 0, 0, 0L);

        public int medals(Medal medal) {
            return switch (medal) {
                case BRONZE -> bronze;
                case SILVER -> silver;
                case GOLD -> gold;
            };
        }

        public boolean any() {
            return bronze > 0 || silver > 0 || gold > 0;
        }
    }

    /** "2x Gold medal", "Gold Medal x2", "Gold medals: 2", "Gold medal". */
    private static final Pattern MEDAL = Pattern.compile(
            "^(?:([\\d,]+)\\s*x?\\s+)?(bronze|silver|gold)\\s+medals?(?:\\s*[:x]\\s*([\\d,]+))?$",
            Pattern.CASE_INSENSITIVE);
    /** "15x Jacob's Ticket", "Jacob's Ticket x15". */
    private static final Pattern TICKET = Pattern.compile(
            "^(?:([\\d,]+)\\s*x?\\s+)?jacob'?s\\s+tickets?(?:\\s*[:x]\\s*([\\d,]+))?$",
            Pattern.CASE_INSENSITIVE);
    /** "250,000 Coins". */
    private static final Pattern COINS = Pattern.compile("^([\\d,]+)\\s+coins?$", Pattern.CASE_INSENSITIVE);

    private MedalText() {
    }

    /**
     * The {@code Cost} block of one shop offer's colour-stripped lore: the lines after a
     * {@code Cost}/{@code Cost:} heading up to the next blank line. {@link Cost#NONE} when there is
     * no such block or it names no medal.
     */
    public static Cost parseCost(List<String> lore) {
        int bronze = 0;
        int silver = 0;
        int gold = 0;
        int tickets = 0;
        long coins = 0;
        boolean inBlock = false;
        for (String raw : lore) {
            String line = raw == null ? "" : raw.trim();
            if (!inBlock) {
                String lower = line.toLowerCase(Locale.ROOT);
                inBlock = lower.equals("cost") || lower.equals("cost:");
                continue;
            }
            if (line.isEmpty()) {
                break;
            }
            Matcher medal = MEDAL.matcher(line);
            if (medal.matches()) {
                int n = amount(medal.group(1), medal.group(3));
                switch (medal.group(2).toLowerCase(Locale.ROOT)) {
                    case "bronze" -> bronze += n;
                    case "silver" -> silver += n;
                    default -> gold += n;
                }
                continue;
            }
            Matcher ticket = TICKET.matcher(line);
            if (ticket.matches()) {
                tickets += amount(ticket.group(1), ticket.group(2));
                continue;
            }
            Matcher coin = COINS.matcher(line);
            if (coin.matches()) {
                coins += number(coin.group(1));
            }
        }
        Cost cost = new Cost(bronze, silver, gold, tickets, coins);
        return cost.any() ? cost : Cost.NONE;
    }

    /**
     * Medal counts named in these lines, as {@code [bronze, silver, gold]}; {@code -1} for a tier no
     * line names. Only meant for the medal inventory - a shop cost line has the same shape.
     */
    public static int[] parseInventory(List<String> lines) {
        int[] out = {-1, -1, -1};
        for (String raw : lines) {
            Matcher medal = MEDAL.matcher(raw == null ? "" : raw.trim());
            if (medal.matches() && (medal.group(1) != null || medal.group(3) != null)) {
                out[Medal.valueOf(medal.group(2).toUpperCase(Locale.ROOT)).ordinal()] =
                        amount(medal.group(1), medal.group(3));
            }
        }
        return out;
    }

    private static int amount(String before, String after) {
        String text = before != null ? before : after;
        return text == null ? 1 : (int) Math.min(Integer.MAX_VALUE, number(text));
    }

    private static long number(String text) {
        try {
            return Long.parseLong(text.replace(",", ""));
        } catch (NumberFormatException tooLong) {
            return 0L;
        }
    }
}
