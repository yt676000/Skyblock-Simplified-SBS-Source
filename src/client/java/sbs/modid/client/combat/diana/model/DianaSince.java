/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.model;

import java.util.List;
import java.util.Locale;

/**
 * Every "how many since" counter the {@code !since} party command can answer.
 *
 * <p>Each constant states both halves of its rule, so the rule lives in one place: what moves it up
 * ({@link #counts} and {@link #mob}) and what puts it back to zero (the creature itself for the
 * "mobs since" counters, otherwise {@link #resetItem} under {@link #resetShare}). The constant's name
 * is its key in the profile's stats file and is never renamed.
 */
public enum DianaSince {

    MOBS_SINCE_INQ("Mobs since Inquisitor", Counts.EVERY_MOB, Mobs.INQUISITOR, null, Share.ANY,
            "inq", "inqs", "inquisitor", "inquisitors", "inquis"),
    MOBS_SINCE_KING("Mobs since King Minos", Counts.EVERY_MOB, Mobs.KING, null, Share.ANY,
            "king", "kings"),
    MOBS_SINCE_MANTI("Mobs since Manticore", Counts.EVERY_MOB, Mobs.MANTICORE, null, Share.ANY,
            "manti", "mantis"),
    MOBS_SINCE_SPHINX("Mobs since Sphinx", Counts.EVERY_MOB, Mobs.SPHINX, null, Share.ANY,
            "sphinx", "sphinxs"),

    INQS_SINCE_CHIM("Inquisitors since Chimera", Counts.OWN_MOB, Mobs.INQUISITOR,
            Drops.CHIMERA, Share.OWN, "chim", "chims", "chimera", "chimeras", "book", "books"),
    INQS_SINCE_LS_CHIM("LS Inquisitors since LS Chimera", Counts.LOOTSHARED_MOB, Mobs.INQUISITOR,
            Drops.CHIMERA, Share.LOOTSHARED,
            "chimls", "lschim", "chimerals", "lschimera", "bookls", "lsbook", "lootsharechim"),

    MINOTAURS_SINCE_STICK("Minotaurs since Daedalus Stick", Counts.OWN_MOB, Mobs.MINOTAUR,
            Drops.DAEDALUS_STICK, Share.ANY, "stick", "sticks"),
    CHAMPS_SINCE_RELIC("Champions since Minos Relic", Counts.OWN_MOB, Mobs.CHAMPION,
            Drops.MINOS_RELIC, Share.ANY, "relic", "relics"),

    MANTIS_SINCE_CORE("Manticores since Manti-core", Counts.OWN_MOB, Mobs.MANTICORE,
            Drops.MANTI_CORE, Share.OWN, "core", "cores"),
    MANTIS_SINCE_LS_CORE("LS Manticores since LS Manti-core", Counts.LOOTSHARED_MOB, Mobs.MANTICORE,
            Drops.MANTI_CORE, Share.LOOTSHARED, "corels", "lscore"),
    MANTIS_SINCE_STINGER("Manticores since Fateful Stinger", Counts.OWN_MOB, Mobs.MANTICORE,
            Drops.FATEFUL_STINGER, Share.OWN, "stinger", "stingers"),
    MANTIS_SINCE_LS_STINGER("LS Manticores since LS Fateful Stinger", Counts.LOOTSHARED_MOB,
            Mobs.MANTICORE, Drops.FATEFUL_STINGER, Share.LOOTSHARED, "stingerls", "lsstinger"),

    KINGS_SINCE_WOOL("Kings since Shimmering Wool", Counts.OWN_MOB, Mobs.KING,
            Drops.SHIMMERING_WOOL, Share.OWN, "wool", "wools"),
    KINGS_SINCE_LS_WOOL("LS Kings since LS Shimmering Wool", Counts.LOOTSHARED_MOB, Mobs.KING,
            Drops.SHIMMERING_WOOL, Share.LOOTSHARED, "woolls", "lswool"),

    SPHINX_SINCE_FOOD("Sphinxes since Brain Food", Counts.OWN_MOB, Mobs.SPHINX,
            Drops.BRAIN_FOOD, Share.OWN, "food", "brainfood"),
    SPHINX_SINCE_LS_FOOD("LS Sphinxes since LS Brain Food", Counts.LOOTSHARED_MOB, Mobs.SPHINX,
            Drops.BRAIN_FOOD, Share.LOOTSHARED, "foodls", "lsfood", "brainfoodls"),
    SPHINX_SINCE_LOOTING("Sphinxes since Looting VII", Counts.OWN_MOB, Mobs.SPHINX,
            Drops.LOOTING_7, Share.OWN, "looting", "looting7", "loot7"),
    SPHINX_SINCE_LS_LOOTING("LS Sphinxes since LS Looting VII", Counts.LOOTSHARED_MOB, Mobs.SPHINX,
            Drops.LOOTING_7, Share.LOOTSHARED, "lootingls", "lslooting", "looting7ls");

    /** What moves a counter up by one. */
    public enum Counts {
        /** Every creature one of the player's own burrows spawns; reset when {@link #mob} spawns. */
        EVERY_MOB,
        /** Each own spawn of {@link #mob}. */
        OWN_MOB,
        /** Each lootshared kill of {@link #mob}. */
        LOOTSHARED_MOB
    }

    /** Which drops of {@link #resetItem} put the counter back to zero. */
    public enum Share {
        OWN, LOOTSHARED, ANY;

        public boolean accepts(boolean lootshared) {
            return this == ANY || (this == LOOTSHARED) == lootshared;
        }
    }

    /** The creature keys the stats store files spawns under (the name, upper-cased, as a key). */
    public static final class Mobs {
        public static final String INQUISITOR = "MINOS_INQUISITOR";
        public static final String KING = "KING_MINOS";
        public static final String SPHINX = "SPHINX";
        public static final String MANTICORE = "MANTICORE";
        public static final String CHAMPION = "MINOS_CHAMPION";
        public static final String MINOTAUR = "MINOTAUR";
        public static final String CRETAN_BULL = "CRETAN_BULL";
        public static final String HUNTER = "MINOS_HUNTER";

        private Mobs() {
        }
    }

    /** The price ids of the drops a counter waits for - the ids {@code DianaLoot} books them under. */
    public static final class Drops {
        public static final String CHIMERA = "ENCHANTMENT_ULTIMATE_CHIMERA_1";
        public static final String DAEDALUS_STICK = "DAEDALUS_STICK";
        public static final String MINOS_RELIC = "MINOS_RELIC";
        public static final String MANTI_CORE = "MANTI_CORE";
        public static final String FATEFUL_STINGER = "FATEFUL_STINGER";
        public static final String SHIMMERING_WOOL = "SHIMMERING_WOOL";
        public static final String BRAIN_FOOD = "BRAIN_FOOD";
        public static final String LOOTING_7 = "ENCHANTMENT_LOOTING_7";

        private Drops() {
        }
    }

    private final String label;
    private final Counts counts;
    private final String mob;
    private final String resetItem;
    private final Share resetShare;
    private final List<String> aliases;

    DianaSince(String label, Counts counts, String mob, String resetItem, Share resetShare,
               String... aliases) {
        this.label = label;
        this.counts = counts;
        this.mob = mob;
        this.resetItem = resetItem;
        this.resetShare = resetShare;
        this.aliases = List.of(aliases);
    }

    /** How the party reply names it: "Mobs since Inquisitor". */
    public String label() {
        return label;
    }

    public Counts counts() {
        return counts;
    }

    /** The creature key this counter watches. */
    public String mob() {
        return mob;
    }

    /** The drop that resets it, or {@code null} for a "mobs since" counter. */
    public String resetItem() {
        return resetItem;
    }

    public Share resetShare() {
        return resetShare;
    }

    /** The counter {@code word} names ("inq", "chimls"), or {@code null}. */
    public static DianaSince byAlias(String word) {
        if (word == null) {
            return null;
        }
        String needle = word.trim().toLowerCase(Locale.ROOT);
        for (DianaSince since : values()) {
            if (since.aliases.contains(needle)) {
                return since;
            }
        }
        return null;
    }
}
