/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import sbs.modid.client.combat.diana.model.DianaSince;
import sbs.modid.client.combat.diana.model.DianaSince.Drops;
import sbs.modid.client.combat.diana.model.DianaSince.Mobs;
import sbs.modid.client.core.util.NumberDisplay;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Function;

/**
 * What a Diana {@code !command} in party chat answers: the text only, from a {@link DianaStatsData}.
 *
 * <p>Free of Minecraft and of the config so every reply is tested as text. The aliases follow the
 * names SkyblockOverhaul's users already type ({@code !chim}, {@code !since inq}, {@code !lsinq}),
 * so a party with players on both mods asks one way; the answers are worded here.
 *
 * <p>A percentage is the count over what drops it - Inquisitors for a Chimera, all creatures for an
 * Inquisitor - with two decimals, and more when a non-zero rate would otherwise read "0.00".
 */
public final class DianaPartyReplies {

    /** What {@code !profit} prices with: the Diana Profit card's settings, supplied by the caller. */
    public interface Pricing {
        long profit(DianaLootLedger ledger);

        String label();
    }

    private record Ask(DianaStatsData data, String argument, Pricing pricing) {
    }

    private static final Map<String, Function<Ask, String>> COMMANDS = new HashMap<>();

    /**
     * The longest reply text: the chat packet holds 256 characters, and "/pc " plus the SBS tag go
     * in front of it.
     */
    static final int MAX_LINE = 240;

    /**
     * What {@code !diana} answers - the main names only, since the whole list with every alias would
     * not fit one party message.
     */
    static final String LIST = "Diana: !since <inq/chim/stick/relic/core/wool...> !inq !king !sphinx !manti"
            + " !chim !relic !stick !core !stinger !wool !food !looting !urn !hilt !feathers !coins"
            + " !burrows !mobs !profit !mf !playtime !stats <name> (ls for lootshare: !chimls)";

    static {
        // ------------------------------------------------------------ rare creatures
        rareMob("Inquisitor", Mobs.INQUISITOR, "inq", "inqs", "inquisitor", "inquis");
        rareMob("King Minos", Mobs.KING, "king", "kings");
        rareMob("Sphinx", Mobs.SPHINX, "sphinx", "sphinxs");
        rareMob("Manticore", Mobs.MANTICORE, "manti", "mantis");
        lootsharedMob("Inquisitor LS", Mobs.INQUISITOR, "inqls", "inqsls", "inquisitorls", "inquisls",
                "lsinq", "lsinqs", "lsinquisitor", "lsinquis");
        lootsharedMob("King Minos LS", Mobs.KING, "kingls", "kingsls", "lsking");
        lootsharedMob("Sphinx LS", Mobs.SPHINX, "sphinxls", "sphinxsls", "lssphinx");
        lootsharedMob("Manticore LS", Mobs.MANTICORE, "mantils", "mantisls", "lsmanti");

        // ------------------------------------------------------------ Chimera
        register(ask -> {
            DianaStatsData d = ask.data();
            return "Chimera: " + rated(d.dropsOwn(Drops.CHIMERA), d.mobs(Mobs.INQUISITOR))
                    + " +" + d.dropsLs(Drops.CHIMERA) + " LS";
        }, "chim", "chims", "chimera", "chimeras", "book", "books");
        register(ask -> "Chimera LS: "
                        + rated(ask.data().dropsLs(Drops.CHIMERA), ask.data().mobsLs(Mobs.INQUISITOR)),
                "chimls", "chimerals", "bookls", "lschim", "lschimera", "lsbook", "lootsharechim");

        // ------------------------------------------------------------ creature drops
        drop("Minos Relics", Drops.MINOS_RELIC, Mobs.CHAMPION, false, "relic", "relics");
        drop("Daedalus Sticks", Drops.DAEDALUS_STICK, Mobs.MINOTAUR, false, "stick", "sticks");
        drop("Manti-cores", Drops.MANTI_CORE, Mobs.MANTICORE, false, "core", "cores", "manticore");
        drop("Manti-cores LS", Drops.MANTI_CORE, Mobs.MANTICORE, true,
                "corels", "manticorels", "lscore", "lsmanticore");
        drop("Fateful Stingers", Drops.FATEFUL_STINGER, Mobs.MANTICORE, false,
                "stinger", "stingers", "fatefulstinger");
        drop("Fateful Stingers LS", Drops.FATEFUL_STINGER, Mobs.MANTICORE, true,
                "stingerls", "fatefulstingerls", "lsstinger", "lsfatefulstinger");
        drop("Shimmering Wool", Drops.SHIMMERING_WOOL, Mobs.KING, false,
                "wool", "shimmering", "shimmeringwool");
        drop("Shimmering Wool LS", Drops.SHIMMERING_WOOL, Mobs.KING, true,
                "woolls", "shimmeringwoolls", "lswool", "lsshimmering", "lsshimmeringwool");
        drop("Brain Food", Drops.BRAIN_FOOD, Mobs.SPHINX, false, "food", "brainfood", "brain");
        drop("Brain Food LS", Drops.BRAIN_FOOD, Mobs.SPHINX, true,
                "foodls", "brainfoodls", "lsfood", "lsbrainfood", "lsbrain");
        drop("Looting VII", Drops.LOOTING_7, Mobs.SPHINX, false, "looting", "looting7", "loot7");
        drop("Looting VII LS", Drops.LOOTING_7, Mobs.SPHINX, true,
                "lootingls", "looting7ls", "lslooting", "lsloot7");
        drop("Cretan Urns", "CRETAN_URN", Mobs.CRETAN_BULL, false, "urn", "urns", "cretanurn");
        drop("Hilts of Revelations", "HILT_OF_REVELATIONS", Mobs.HUNTER, false,
                "hilt", "hilts", "hiltofrevelations");

        // ------------------------------------------------------------ shards
        shard("King Minos Shards", "King Minos", Mobs.KING, "kingshard", "kingshards");
        shard("Sphinx Shards", "Sphinx", Mobs.SPHINX, "sphinxshard", "sphinxshards");
        shard("Minotaur Shards", "Minotaur", Mobs.MINOTAUR, "minotaurshard", "minotaurshards");
        shard("Cretan Bull Shards", "Cretan Bull", Mobs.CRETAN_BULL,
                "cretanshard", "cretanshards", "certanshard", "certanshards");

        // ------------------------------------------------------------ burrow loot and totals
        register(ask -> "Griffin Feathers: " + ask.data().dropsTotal("GRIFFIN_FEATHER"), "feathers", "feather");
        register(ask -> "Mythos Fragments: " + ask.data().dropsTotal("MYTHOS_FRAGMENT"),
                "frags", "frag", "mythofrag", "mythosfragment");
        register(ask -> "Braided Griffin Feathers: " + rated(ask.data().dropsTotal("BRAIDED_GRIFFIN_FEATHER"),
                ask.data().ledger().burrows) + " of burrows", "braided", "braideds");
        register(ask -> "Mythological Dyes: " + ask.data().dyes, "dye", "dyes");
        register(ask -> "Coins: " + String.format(Locale.US, "%,d", ask.data().ledger().coins), "coins");
        register(ask -> {
            DianaLootLedger l = ask.data().ledger();
            return "Burrows: " + String.format(Locale.US, "%,d", l.burrows) + " (" + perHour(l.burrows, l.activeMs) + "/h)";
        }, "burrows", "burrow");
        register(ask -> {
            DianaLootLedger l = ask.data().ledger();
            return "Mobs: " + String.format(Locale.US, "%,d", l.mobs) + " (" + perHour(l.mobs, l.activeMs) + "/h)";
        }, "mobs", "mob");
        register(ask -> "Playtime: " + duration(ask.data().ledger().activeMs), "playtime");
        register(ask -> {
            DianaLootLedger l = ask.data().ledger();
            long profit = ask.pricing().profit(l);
            return "Profit: " + NumberDisplay.shorten(profit) + " (" + ask.pricing().label() + "), "
                    + NumberDisplay.shorten(DianaLootLedger.perHour(profit, l.activeMs)) + "/h";
        }, "profit", "profits");
        register(ask -> magicFind(ask.data()), "mf", "magicfind");

        // ------------------------------------------------------------ since
        register(ask -> {
            DianaSince counter = ask.argument() == null ? DianaSince.MOBS_SINCE_INQ
                    : DianaSince.byAlias(ask.argument());
            return counter == null ? null : counter.label() + ": " + ask.data().since(counter);
        }, "since");

        register(ask -> LIST, "diana");
    }

    /** The drops {@code !mf} reports, in its order: label, price id. */
    private static final List<String[]> MAGIC_FIND = List.of(
            new String[] {"Chimera", Drops.CHIMERA},
            new String[] {"Stick", Drops.DAEDALUS_STICK},
            new String[] {"Relic", Drops.MINOS_RELIC},
            new String[] {"Core", Drops.MANTI_CORE},
            new String[] {"Stinger", Drops.FATEFUL_STINGER},
            new String[] {"Wool", Drops.SHIMMERING_WOOL},
            new String[] {"Food", Drops.BRAIN_FOOD},
            new String[] {"Looting", Drops.LOOTING_7});

    private DianaPartyReplies() {
    }

    /**
     * The answer to {@code !command [argument]}, or {@code null} when {@code command} (without the
     * "!") is no Diana command or has nothing to say to that argument.
     */
    public static String reply(String command, String argument, DianaStatsData data, Pricing pricing) {
        if (command == null || data == null) {
            return null;
        }
        Function<Ask, String> handler = COMMANDS.get(command.toLowerCase(Locale.ROOT));
        return handler == null ? null : handler.apply(new Ask(data, argument, pricing));
    }

    /** Whether {@code command} asks for the one-line summary ({@code !stats}, {@code !sessionstats}, ...). */
    public static boolean isStats(String command) {
        return switch (command) {
            case "stats", "stat", "totalstats", "totalstat", "sessionstats", "sessionstat" -> true;
            default -> false;
        };
    }

    /** Whether a summary request is for this session rather than the profile's all time. */
    public static boolean isSessionStats(String command) {
        return command.startsWith("session");
    }

    /**
     * Everything at once, in one party line - only the parts that are not zero, because Hypixel cuts
     * a message at 256 characters.
     */
    public static String stats(DianaStatsData d, Pricing pricing, boolean session) {
        DianaLootLedger l = d.ledger();
        long profit = pricing.profit(l);
        StringJoiner out = new StringJoiner(" | ", session ? "Session: " : "Diana: ", "");
        out.add(duration(l.activeMs));
        out.add("Profit " + NumberDisplay.shorten(profit) + " ("
                + NumberDisplay.shorten(DianaLootLedger.perHour(profit, l.activeMs)) + "/h)");
        out.add("Burrows " + NumberDisplay.shorten(l.burrows) + " (" + perHour(l.burrows, l.activeMs) + "/h)");
        out.add("Mobs " + NumberDisplay.shorten(l.mobs));
        addRated(out, "Inq", d.mobs(Mobs.INQUISITOR), l.mobs);
        addCount(out, "LS Inq", d.mobsLs(Mobs.INQUISITOR));
        addRated(out, "King", d.mobs(Mobs.KING), l.mobs);
        addRated(out, "Manti", d.mobs(Mobs.MANTICORE), l.mobs);
        addRated(out, "Sphinx", d.mobs(Mobs.SPHINX), l.mobs);
        addRated(out, "Chim", d.dropsOwn(Drops.CHIMERA), d.mobs(Mobs.INQUISITOR));
        addCount(out, "LS Chim", d.dropsLs(Drops.CHIMERA));
        addRated(out, "Stick", d.dropsTotal(Drops.DAEDALUS_STICK), d.mobs(Mobs.MINOTAUR));
        addRated(out, "Relic", d.dropsTotal(Drops.MINOS_RELIC), d.mobs(Mobs.CHAMPION));
        addRated(out, "Core", d.dropsOwn(Drops.MANTI_CORE), d.mobs(Mobs.MANTICORE));
        addRated(out, "Wool", d.dropsOwn(Drops.SHIMMERING_WOOL), d.mobs(Mobs.KING));
        return out.toString();
    }

    // ------------------------------------------------------------------ registration

    private static void register(Function<Ask, String> handler, String... aliases) {
        for (String alias : aliases) {
            if (COMMANDS.putIfAbsent(alias, handler) != null) {
                throw new IllegalStateException("Diana party command registered twice: " + alias);
            }
        }
    }

    private static void rareMob(String label, String mob, String... aliases) {
        register(ask -> label + ": " + rated(ask.data().mobs(mob), ask.data().ledger().mobs), aliases);
    }

    private static void lootsharedMob(String label, String mob, String... aliases) {
        register(ask -> label + ": " + ask.data().mobsLs(mob), aliases);
    }

    /** A creature drop over the creature that drops it; lootshared over lootshared kills. */
    private static void drop(String label, String id, String mob, boolean lootshared, String... aliases) {
        register(ask -> {
            DianaStatsData d = ask.data();
            return lootshared
                    ? label + ": " + rated(d.dropsLs(id), d.mobsLs(mob))
                    : label + ": " + rated(d.dropsOwn(id), d.mobs(mob));
        }, aliases);
    }

    private static void shard(String label, String name, String mob, String... aliases) {
        register(ask -> label + ": " + rated(ask.data().shards(name), ask.data().mobs(mob)), aliases);
    }

    // ------------------------------------------------------------------ formatting

    /** "3 (25.00%)". */
    static String rated(long count, long of) {
        return count + " (" + percent(count, of) + "%)";
    }

    /**
     * {@code count} of {@code of} in percent, two decimals, HALF_UP. A non-zero count that rounds to
     * zero gets as many more decimals as it needs (up to eight), so a rare drop never reads "0.00".
     */
    static String percent(long count, long of) {
        if (of <= 0 || count <= 0) {
            return "0.00";
        }
        BigDecimal value = BigDecimal.valueOf(count).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(of), 12, RoundingMode.HALF_UP);
        int scale = 2;
        BigDecimal shown = value.setScale(scale, RoundingMode.HALF_UP);
        while (shown.signum() == 0 && scale < 8) {
            scale++;
            shown = value.setScale(scale, RoundingMode.HALF_UP);
        }
        return shown.toPlainString();
    }

    /** {@code value} per active hour, one decimal; "0" before a minute of activity. */
    static String perHour(long value, long activeMs) {
        if (activeMs < DianaLootLedger.MIN_RATE_MS) {
            return "0";
        }
        return String.format(Locale.ROOT, "%.1f", value * 3_600_000.0 / activeMs);
    }

    /** "1d 3h 12m", "12m", "45s". */
    static String duration(long millis) {
        long seconds = Math.max(0L, millis) / 1000L;
        if (seconds < 60) {
            return seconds + "s";
        }
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;
        StringBuilder out = new StringBuilder();
        if (days > 0) {
            out.append(days).append("d ");
        }
        if (hours > 0) {
            out.append(hours % 24).append("h ");
        }
        return out.append(minutes % 60).append('m').toString();
    }

    private static String magicFind(DianaStatsData d) {
        StringJoiner out = new StringJoiner(", ", "Best Magic Find: ", "");
        out.setEmptyValue("Best Magic Find: no drop with Magic Find yet");
        for (String[] entry : MAGIC_FIND) {
            int best = d.bestMagicFind(entry[1]);
            if (best > 0) {
                out.add(entry[0] + " " + best + "%");
            }
        }
        return out.toString();
    }

    private static void addRated(StringJoiner out, String label, long count, long of) {
        if (count > 0) {
            addIfRoom(out, label + " " + count + " (" + percent(count, of) + "%)");
        }
    }

    private static void addCount(StringJoiner out, String label, long count) {
        if (count > 0) {
            addIfRoom(out, label + " " + count);
        }
    }

    /** Drops a part that would push the summary past {@link #MAX_LINE}, rather than cutting it in half. */
    private static void addIfRoom(StringJoiner out, String part) {
        if (out.length() + 3 + part.length() <= MAX_LINE) {
            out.add(part);
        }
    }
}
