/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.logic;

import sbs.modid.client.core.item.Rarity;

import java.util.List;

/** Chooses which of a chest's items the reel stops on. Pure, so it is tested without a client. */
public final class RevealPick {

    /**
     * One item in the chest.
     *
     * @param value  what the whole stack sells for, or {@code null} when it could not be priced
     * @param rarity its rarity, {@code COMMON} when unknown
     */
    public record Candidate(String name, Long value, Rarity rarity) {
        boolean essence() {
            return name.endsWith(" Essence");
        }
    }

    private RevealPick() {
    }

    /**
     * The best item: the most valuable one, essence only when there is nothing else (every chest
     * holds some). When an item has no price, prices cannot order the chest and rarity goes first,
     * so an unpriced rare drop is not passed over for a priced book.
     *
     * @return its index, or -1 for an empty chest
     */
    public static int best(List<Candidate> items) {
        boolean onlyEssence = items.stream().allMatch(Candidate::essence);
        boolean priced = items.stream().filter(c -> onlyEssence || !c.essence()).allMatch(c -> c.value() != null);
        int best = -1;
        for (int i = 0; i < items.size(); i++) {
            Candidate item = items.get(i);
            if (item.essence() && !onlyEssence) {
                continue;
            }
            if (best < 0 || better(item, items.get(best), priced)) {
                best = i;
            }
        }
        return best;
    }

    private static boolean better(Candidate a, Candidate b, boolean priced) {
        // Rarity is declared from the highest tier down.
        if (!priced && a.rarity() != b.rarity()) {
            return a.rarity().ordinal() < b.rarity().ordinal();
        }
        long left = a.value() == null ? -1 : a.value();
        long right = b.value() == null ? -1 : b.value();
        return left > right;
    }
}
