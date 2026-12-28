/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.ui.screen;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** How {@link PickListScreen} reads and compares names; no game class, so it can be tested. */
final class PickNames {

    private PickNames() {
    }

    /** The names in a comma-separated setting, trimmed, in order, without blanks. */
    static Set<String> split(String raw) {
        Set<String> names = new LinkedHashSet<>();
        if (raw != null) {
            for (String part : raw.split(",")) {
                if (!part.isBlank()) {
                    names.add(part.trim());
                }
            }
        }
        return names;
    }

    /** How two spellings of one name are compared: no case, and {@code minecraft:} is implied. */
    static String key(String name) {
        String lower = name.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("minecraft:") ? lower.substring("minecraft:".length()) : lower;
    }
}
