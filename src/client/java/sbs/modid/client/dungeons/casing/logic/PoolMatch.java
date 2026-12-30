/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.logic;

import sbs.modid.client.dungeons.casing.model.CaseItem;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds a chest's content line ("Enchanted Book (Bank I)") in the chest's pool, for its icon and rarity. */
public final class PoolMatch {

    private static final Pattern BOOK = Pattern.compile("Enchanted Book \\((.+) ([IVX]+)\\)");
    private static final Pattern ESSENCE = Pattern.compile("(\\w+) Essence");
    private static final Pattern NON_ID = Pattern.compile("[^A-Z0-9]+");

    private PoolMatch() {
    }

    /** The pool's entry for a line, or {@code null}. */
    public static CaseItem find(String line, List<CaseItem> pool) {
        String id;
        Matcher book = BOOK.matcher(line);
        Matcher essence = ESSENCE.matcher(line);
        if (book.matches()) {
            id = shape(book.group(1)) + ";" + roman(book.group(2));
        } else if (essence.matches()) {
            id = "ESSENCE_" + shape(essence.group(1));
        } else {
            id = shape(line);
        }
        for (CaseItem item : pool) {
            // Ultimate books lose their prefix on the contents line: "Bank I" is ULTIMATE_BANK.
            if (item.id().equals(id) || item.id().equals("ULTIMATE_" + id)) {
                return item;
            }
        }
        return null;
    }

    private static String shape(String name) {
        return NON_ID.matcher(name.toUpperCase(Locale.ROOT).replace("'S", "").replace("'", "")).replaceAll("_");
    }

    private static int roman(String text) {
        int total = 0;
        int previous = 0;
        for (int i = text.length() - 1; i >= 0; i--) {
            int value = switch (text.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                default -> 10;
            };
            total += value < previous ? -value : value;
            previous = Math.max(previous, value);
        }
        return total;
    }
}
