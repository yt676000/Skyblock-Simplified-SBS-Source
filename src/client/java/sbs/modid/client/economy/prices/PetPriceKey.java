/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.prices;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The lowest-BIN key of a pet: type + rarity + level bucket, e.g. {@code PET_GUARDIAN_MYTHIC} or
 * {@code PET_GUARDIAN_MYTHIC_LVL100}. Pure; both sides (the auction crawl, from {@code item_name}
 * and {@code tier}; a hovered stack, from {@code petInfo} type and its rarity) build it here.
 *
 * <p>Why: the crawl used to key every auction by its normalised name, and the name drops the
 * level and has no rarity, so every Guardian pet - common to mythic, level 1 to 100 - shared one
 * key whose minimum was the cheapest common (a mythic listed at 5M read "LBIN 10K", in-game
 * 2026-11-27). Levels split at 100: level 1 and level 100 pets differ by orders of magnitude.
 */
public final class PetPriceKey {

    private static final Pattern LEVEL = Pattern.compile("(?i)^\\s*\\[Lvl\\s*([0-9]+)]\\s*");
    private static final Pattern FORMATTING = Pattern.compile("§.");
    private static final Pattern NON_KEY = Pattern.compile("[^A-Z0-9]+");
    private static final Pattern EDGES = Pattern.compile("^_+|_+$");

    private PetPriceKey() {
    }

    /** The pet level from a "[Lvl N] Name" display name, or -1 when it is not a pet name. */
    public static int level(String displayName) {
        if (displayName == null) {
            return -1;
        }
        Matcher m = LEVEL.matcher(FORMATTING.matcher(displayName).replaceAll(""));
        if (!m.find()) {
            return -1;
        }
        try {
            return Integer.parseInt(m.group(1));
        } catch (NumberFormatException tooLong) {
            return -1;
        }
    }

    /** The pet type from a "[Lvl N] Name" display name ("ENDER_DRAGON"), or null when not a pet. */
    public static String typeFromName(String displayName) {
        if (level(displayName) < 0) {
            return null;
        }
        String clean = LEVEL.matcher(FORMATTING.matcher(displayName).replaceAll("")).replaceFirst("");
        String type = EDGES.matcher(NON_KEY.matcher(clean.toUpperCase(Locale.ROOT)).replaceAll("_")).replaceAll("");
        return type.isEmpty() ? null : type;
    }

    /** The key for a pet of this type, rarity and level; null when type or rarity is missing. */
    public static String of(String type, String rarity, int level) {
        if (type == null || type.isBlank() || rarity == null || rarity.isBlank()) {
            return null;
        }
        return "PET_" + type.toUpperCase(Locale.ROOT) + "_" + rarity.toUpperCase(Locale.ROOT)
                + (level >= 100 ? "_LVL100" : "");
    }

    /** The key for an auction listing, or null when the listing is not a pet. */
    public static String forAuction(String itemName, String tier) {
        return of(typeFromName(itemName), tier, level(itemName));
    }
}
