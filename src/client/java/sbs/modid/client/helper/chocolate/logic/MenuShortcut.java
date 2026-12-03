/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.chocolate.logic;

import sbs.modid.client.helper.chocolate.model.ChocolateSnapshot;
import sbs.modid.client.helper.chocolate.model.FactoryUpgrade;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;

/**
 * The Chocolate Factory's part of its {@code SkyBlock Menu} button: the live tooltip, built from the
 * last factory reading on plain values so it can be tested without a game.
 *
 * <p>The button itself - where it sits, when it is drawn, the click and its cooldown - is one entry
 * of the SkyBlock Menu buttons ({@code helper/skyblockmenu/logic/MenuButtons}); the entry marked
 * {@code MenuButton.BUILTIN_CHOCOLATE} asks this class for its tooltip.
 */
public final class MenuShortcut {

    private MenuShortcut() {
    }

    /**
     * The button's tooltip, colour codes included. Numbers come from the last factory reading and
     * that reading's age is always the line after them, because none of it is live.
     *
     * @param snapshot  the profile's last capture; never null
     * @param helperOn  whether the factory reader is switched on - without it there is never a
     *                  reading, and the hint has to say so rather than promise one
     * @param now       {@code System.currentTimeMillis()}
     * @param format    how a number is written ({@code NumberDisplay::format} in game)
     */
    public static List<String> tooltip(ChocolateSnapshot snapshot, boolean helperOn, long now,
                                       DoubleFunction<String> format) {
        List<String> lines = new ArrayList<>(8);
        lines.add("§6Chocolate Factory");
        if (snapshot == null || snapshot.empty()) {
            lines.add(helperOn
                    ? "§7Open it once to see your numbers here"
                    : "§7Switch on the Chocolate Factory helper to see your numbers here");
        } else {
            if (snapshot.balance >= 0) {
                lines.add("§7Chocolate: §f" + format.apply(snapshot.balance));
            }
            if (snapshot.perSecond > 0) {
                lines.add("§7Per second: §f" + format.apply(snapshot.perSecond));
            }
            FactoryUpgrade best = UpgradeRanking.best(snapshot.upgrades);
            if (best != null) {
                lines.add("§7Best next upgrade: §f" + best.name());
            }
            lines.add("§8Read " + age(snapshot.capturedAt, now));
        }
        lines.add("");
        lines.add("§eClick to open");
        return lines;
    }

    /** How long ago {@code capturedAt} was, the way the factory page and the tooltip both say it. */
    public static String age(long capturedAt, long now) {
        long minutes = Math.max(0, now - capturedAt) / 60_000L;
        return minutes < 1 ? "just now"
                : minutes < 60 ? minutes + " min ago" : (minutes / 60) + " h ago";
    }
}
