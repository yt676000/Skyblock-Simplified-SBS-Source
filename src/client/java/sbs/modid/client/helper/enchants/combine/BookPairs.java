/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.enchants.combine;

import sbs.modid.client.economy.itemvalue.EnchantMarketRules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToIntFunction;

/**
 * Which of the Enchanted Books you carry combine in an anvil: same enchant, same tier, and the next
 * tier is one an anvil can make ({@link EnchantMarketRules#combinedTier}). Pure.
 */
final class BookPairs {

    /** A book with exactly one enchant. {@code enchant} is the lower-case item-data key. */
    record Book(String enchant, int tier) implements Comparable<Book> {
        @Override
        public int compareTo(Book other) {
            int byName = enchant.compareTo(other.enchant);
            return byName != 0 ? byName : Integer.compare(tier, other.tier);
        }
    }

    /** Equal books and what two of them become. {@code inAnvil} when one already lies in the anvil. */
    record Group(Book book, int count, int resultTier, boolean inAnvil) {
    }

    private BookPairs() {
    }

    /**
     * The groups worth showing, in a stable order.
     *
     * @param carried  every single-enchant book in the player's inventory
     * @param inMenu   every single-enchant book in the menu's own slots (empty outside an anvil).
     *                 Exactly one is a book waiting for its partner; with two the anvil is filled and
     *                 a third would be its result, so none of them is matched then.
     * @param knownMax highest known tier of an enchant, 0 when unknown
     */
    static List<Group> find(Collection<Book> carried, Collection<Book> inMenu, ToIntFunction<String> knownMax) {
        Book waiting = inMenu.size() == 1 ? inMenu.iterator().next() : null;
        Map<Book, Integer> counts = new TreeMap<>();
        for (Book book : carried) {
            counts.merge(book, 1, Integer::sum);
        }
        List<Group> out = new ArrayList<>();
        counts.forEach((book, count) -> {
            boolean inAnvil = book.equals(waiting);
            if (count < 2 && !inAnvil) {
                return;
            }
            int result = EnchantMarketRules.combinedTier(book.enchant(), book.tier(),
                    knownMax.applyAsInt(book.enchant()));
            if (result > 0) {
                out.add(new Group(book, count, result, inAnvil));
            }
        });
        return out;
    }
}
