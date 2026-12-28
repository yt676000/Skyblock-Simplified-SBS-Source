/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.playerviewer.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The names the profile picker lists. The picker tells its entries apart by their text, so two
 * profiles must never read the same: a repeated name gets a number.
 */
public final class PvProfileLabels {

    private static final int NAME_MAX = 32;

    private PvProfileLabels() {
    }

    /** One label per profile, in the given order, each different from the ones before it. */
    public static List<String> of(List<PvModel.ProfileRef> profiles) {
        List<String> out = new ArrayList<>(profiles.size());
        for (PvModel.ProfileRef ref : profiles) {
            String base = label(ref);
            String label = base;
            for (int n = 2; out.contains(label); n++) {
                label = base + " #" + n;
            }
            out.add(label);
        }
        return List.copyOf(out);
    }

    /** "Apple", or "Apple (Ironman)" for a profile with a game mode of its own. */
    private static String label(PvModel.ProfileRef ref) {
        String name = ref.cuteName() == null ? "" : PvText.plain(ref.cuteName(), NAME_MAX).trim();
        if (name.isEmpty()) {
            name = "Profile";
        }
        String mode = ref.gameMode() == null ? "" : PvText.plain(ref.gameMode(), NAME_MAX).trim();
        return switch (mode.toLowerCase(Locale.ROOT)) {
            case "", "normal" -> name;
            case "island" -> name + " (Stranded)";   // the API's name for the Stranded mode
            default -> name + " (" + mode.substring(0, 1).toUpperCase(Locale.ROOT) + mode.substring(1) + ")";
        };
    }
}
