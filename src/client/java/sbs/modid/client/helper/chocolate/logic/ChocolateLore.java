/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.chocolate.logic;

import sbs.modid.client.helper.chocolate.model.FactoryUpgrade;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pulls numbers out of Chocolate Factory lore, structurally rather than by remembered wording.
 *
 * <p><b>Captured 2026-12-27</b> with {@code /sbs probe}, a factory of the first prestige: the balance,
 * the seven rabbits, the barn, a maxed upgrade and the locked slots ({@code ChocolateMenuTest}). Not
 * captured: a running Time Tower, stray rabbits and the upgrades of later prestiges. The keywords stay
 * in config for those. What keeps that honest is the shape of the failure: a line that does
 * not match yields "unknown", the slot is dropped from the ranking, and the panel shows fewer
 * entries. It can never invent a cost or a gain, so the recommendation is either right or absent.
 *
 * <p><b>Structural, not transcribed.</b> A cost is "a number on a line that also carries a cost
 * word"; a gain is "a {@code +number} on a line that also says per second". That survives Hypixel
 * rewording the sentence around it, which a remembered full-line regex does not.
 *
 * <p><b>Both number shapes are accepted</b> - grouped ({@code 1,234,567}) and suffixed
 * ({@code 1.23M}). Hypixel writes the first; the second costs one branch and removes a whole class
 * of silent miss. Note that item lore is <i>not</i> rewritten by this mod the way chat is (see
 * {@code docs/issues/core.md}, "the chat parsers were reading text this mod had rewritten") - the
 * suffix branch is defensive, not a workaround for us.
 */
public final class ChocolateLore {

    /** Words that mark a line as stating a price. ESTIMATED. */
    public static final String DEFAULT_COST_WORDS = "cost, price, costs";

    /** Words that mark a line as stating a rate. ESTIMATED. */
    public static final String DEFAULT_RATE_WORDS = "per second, /s, each second";

    /**
     * A number with an optional magnitude suffix: {@code 1234}, {@code 1,234,567}, {@code 12.5},
     * {@code 1.23M}, {@code 450k}.
     *
     * <p>One pattern rather than two, because two means "find a suffixed number anywhere, else a
     * plain one" - and on {@code Cost: 1,000 (2.5M all time)} that reads the wrong number
     * entirely. One pattern takes whichever comes <b>first</b>, which is what "the number on this
     * line" means.
     *
     * <p>The suffix may not be followed by a letter, and that guard is the whole reason it is
     * written out: without it {@code 3 boosts} parses as three billion, and {@code 2 tiers} as two
     * trillion. Every one of {@code k m b t} starts an ordinary English word.
     *
     * <p>The digits are possessive so that {@code 0.2x}, a multiplier, is no figure at all. Allowed
     * to back off, it reads as {@code 0}, and {@code 12x} reads as {@code 1}.
     */
    private static final String FIGURE =
            "(?<![\\d.,])(\\d[\\d,]*+(?:\\.\\d+)?+)(?:\\s*([kKmMbBtT])(?![A-Za-z]))?+(?![A-Za-z])";

    private static final Pattern NUMBER =
            Pattern.compile(FIGURE);

    /** The same, but requiring the {@code +} that distinguishes "this adds" from "this is". */
    private static final Pattern ADDED =
            Pattern.compile("\\+\\s*" + FIGURE);

    /** Points from what an upgrade is now to what it becomes: "UPGRADE ➜ Rabbit Barn II". */
    private static final char BECOMES = '\u279C';

    private static final Pattern NOT_LETTERS = Pattern.compile("[^\\p{L}]+");

    /** A capacity pair: "123/150". */
    private static final Pattern CAPACITY =
            Pattern.compile("(\\d[\\d,]*)\\s*/\\s*(\\d[\\d,]*)");

    private static final Pattern BALANCE = Pattern.compile(FIGURE + "\\s+Chocolate");

    /** What every reader returns when the lore did not yield the value. */
    public static final double UNKNOWN = -1;

    private ChocolateLore() {
    }

    /** The first number on a line, with its magnitude suffix applied, or {@link #UNKNOWN}. */
    public static double number(String line) {
        if (line == null || line.isEmpty()) {
            return UNKNOWN;
        }
        Matcher match = NUMBER.matcher(line);
        return match.find() ? scale(parse(match.group(1)), match.group(2)) : UNKNOWN;
    }

    /**
     * The cost stated somewhere in {@code lore}, or {@link #UNKNOWN}.
     *
     * <p>The factory writes the word as a heading and the figure under it - "Cost", then
     * "500 Chocolate" - so a line that is nothing but a cost word hands over to the next line. Only
     * such a line does: "Reduces the cost of your upgrades" is a sentence, and the number after it
     * is not a price.
     *
     * @param costWords comma-separated keywords that mark a line as a price line
     */
    public static double cost(List<String> lore, String costWords) {
        if (lore == null) {
            return UNKNOWN;
        }
        for (int i = 0; i < lore.size(); i++) {
            String line = lore.get(i);
            if (line == null || !containsAny(line.toLowerCase(Locale.ROOT), costWords)) {
                continue;
            }
            double here = number(line);
            if (here != UNKNOWN) {
                return here;
            }
            if (i + 1 < lore.size() && isOneOf(line, costWords)) {
                return number(lore.get(i + 1));
            }
        }
        return UNKNOWN;
    }

    /** Whether a line consists of one of the words and nothing else but punctuation. */
    private static boolean isOneOf(String line, String words) {
        String bare = NOT_LETTERS.matcher(line).replaceAll(" ").trim();
        for (String word : words.split(",")) {
            if (!word.isBlank() && bare.equalsIgnoreCase(word.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * The added-per-second figure stated in {@code lore}, or {@link #UNKNOWN}.
     *
     * <p>Requires <b>both</b> a rate word and an explicit {@code +}. A line saying what the
     * upgrade produces in total, or what the factory already makes, carries a rate word too - the
     * plus sign is what distinguishes "this adds" from "this is", and reading the second as the
     * first would put an already-owned figure into a payback division.
     *
     * <p><b>A hired rabbit states two figures</b>, both with a plus: what it produces today, in its
     * description, and what the upgrade offers, under the {@code ➜} line. Only the second is about
     * the purchase, and it is the new total ("+24" for a rabbit that makes +23), so the gain is the
     * difference. An offer that is not above today's figure can only be a step and is taken as it is.
     */
    public static double addedPerSecond(List<String> lore, String rateWords) {
        if (lore == null) {
            return UNKNOWN;
        }
        int becomes = 0;
        while (becomes < lore.size()
                && (lore.get(becomes) == null || lore.get(becomes).indexOf(BECOMES) < 0)) {
            becomes++;
        }
        if (becomes == lore.size()) {
            return added(lineWith(lore, rateWords));
        }
        double offered = added(lineWith(lore.subList(becomes, lore.size()), rateWords));
        double today = producedToday(lore.subList(0, becomes), rateWords);
        return offered != UNKNOWN && today != UNKNOWN && offered > today ? offered - today : offered;
    }

    /**
     * What a slot sells, or {@code null} for one without a price: a maxed upgrade, a locked "???", the
     * prestige item, a plain button. A slot that has a price and adds no chocolate per second, like
     * the barn, keeps the price and an unknown gain, which leaves it out of the ranking.
     */
    public static FactoryUpgrade upgrade(int slot, String name, List<String> lore, String costWords,
                                         String rateWords) {
        double cost = cost(lore, costWords);
        if (cost == UNKNOWN) {
            return null;
        }
        double gain = addedPerSecond(lore, rateWords);
        return new FactoryUpgrade(slot, name, (long) cost, gain == UNKNOWN ? FactoryUpgrade.UNKNOWN : gain);
    }

    /**
     * The {@code +N} of a description, whose sentence wraps wherever the line is full: "produce +235
     * Chocolate" can have its "per second" on the next line. The figure is the last one before the
     * rate word.
     */
    private static double producedToday(List<String> description, String rateWords) {
        StringBuilder sentence = new StringBuilder();
        for (String line : description) {
            if (line != null) {
                sentence.append(line.trim()).append(' ');
            }
        }
        String text = sentence.toString();
        int rate = indexOfAny(text.toLowerCase(Locale.ROOT), rateWords);
        if (rate < 0) {
            return UNKNOWN;
        }
        double last = UNKNOWN;
        Matcher figure = ADDED.matcher(text.substring(0, rate));
        while (figure.find()) {
            last = scale(parse(figure.group(1)), figure.group(2));
        }
        return last;
    }

    private static double added(String line) {
        if (line == null) {
            return UNKNOWN;
        }
        Matcher added = ADDED.matcher(line);
        return added.find() ? scale(parse(added.group(1)), added.group(2)) : UNKNOWN;
    }

    /**
     * Chocolate in hand, from the name of the item that shows it: "1,234,567 Chocolate".
     *
     * @return the amount, or {@link #UNKNOWN} for any other name
     */
    public static double balance(String name) {
        Matcher match = name == null ? null : BALANCE.matcher(name.trim());
        return match != null && match.matches()
                ? scale(parse(match.group(1)), match.group(2)) : UNKNOWN;
    }

    /**
     * The plain rate stated in {@code lore} - the factory's own output, with no {@code +}.
     *
     * @return the rate, or {@link #UNKNOWN}
     */
    public static double perSecond(List<String> lore, String rateWords) {
        String line = lineWith(lore, rateWords);
        return line == null ? UNKNOWN : number(line);
    }

    /**
     * A {@code current/max} pair found anywhere in {@code lore}, for the barn and the Time Tower.
     *
     * @return {@code {current, max}}, or {@code null} when no such pair is there
     */
    public static long[] capacity(List<String> lore) {
        if (lore == null) {
            return null;
        }
        for (String line : lore) {
            if (line == null) {
                continue;
            }
            Matcher pair = CAPACITY.matcher(line);
            if (pair.find()) {
                return new long[] {(long) parse(pair.group(1)), (long) parse(pair.group(2))};
            }
        }
        return null;
    }

    /** The first line containing any of the comma-separated {@code words}, or {@code null}. */
    public static String lineWith(List<String> lore, String words) {
        if (lore == null) {
            return null;
        }
        for (String line : lore) {
            if (line != null && containsAny(line.toLowerCase(Locale.ROOT), words)) {
                return line;
            }
        }
        return null;
    }

    private static boolean containsAny(String lowerLine, String words) {
        return indexOfAny(lowerLine, words) >= 0;
    }

    /** Where the first of the words stands in the line, or {@code -1}. */
    private static int indexOfAny(String lowerLine, String words) {
        int first = -1;
        if (words == null) {
            return first;
        }
        for (String raw : words.split(",")) {
            String word = raw.trim().toLowerCase(Locale.ROOT);
            int at = word.isEmpty() ? -1 : lowerLine.indexOf(word);
            if (at >= 0 && (first < 0 || at < first)) {
                first = at;
            }
        }
        return first;
    }

    private static double parse(String digits) {
        try {
            return Double.parseDouble(digits.replace(",", ""));
        } catch (NumberFormatException e) {
            return UNKNOWN;
        }
    }

    private static double scale(double value, String suffix) {
        if (value == UNKNOWN || suffix == null || suffix.isEmpty()) {
            return value;
        }
        return switch (Character.toLowerCase(suffix.charAt(0))) {
            case 'k' -> value * 1_000d;
            case 'm' -> value * 1_000_000d;
            case 'b' -> value * 1_000_000_000d;
            case 't' -> value * 1_000_000_000_000d;
            default -> value;
        };
    }
}
