/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.helper.browser.WebBrowserManager;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Shift + left click on an entry of the "Lotus Atoll" chapter menus, "Trophy Frogs" or "Trophy Fish"
 * opens the matching wiki page in the in-game browser.
 *
 * <p>Task titles map to the page of their subject: "Hunt a Tewtil" → Tewtil, "Catch a Frog Prince"
 * → Frog_Prince. Tasks about tiers, collections or researchers fall back to the area page.
 */
public final class LotusWikiLinks {

    private static final String WIKI = "https://hypixelskyblock.minecraft.wiki/w/";

    private LotusWikiLinks() {
    }

    /** The wiki URL for {@code stack} in a menu titled {@code title}, or null when none applies. */
    public static String urlFor(String title, ItemStack stack) {
        if (title == null || stack == null || stack.isEmpty()) {
            return null;
        }
        String name = plain(stack.getHoverName().getString());
        if (name.isEmpty()) {
            return null;
        }
        String t = plain(title);
        if (t.startsWith("Trophy Frogs")) {
            return WIKI + "Trophy_Frogs";
        }
        if (t.startsWith("Trophy Fish")) {
            return WIKI + "Trophy_Fish";
        }
        if (!t.startsWith("Lotus Atoll")) {
            return null;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.startsWith("chapter ")) {
            return WIKI + "Lotus_Atoll";
        }
        if (lower.contains("trophy frog")) {
            return WIKI + "Trophy_Frogs";
        }
        if (lower.startsWith("reach lotus collection") || lower.startsWith("talk to ")
                || lower.startsWith("explode a lily pad")) {
            return WIKI + "Lotus_Atoll";
        }
        if (lower.startsWith("donate a frogcoin")) {
            return WIKI + "Frogcoin";
        }
        String subject = name
                .replaceFirst("(?i)^(catch|hunt|craft|obtain) (an |a )?", "")
                .replaceFirst("(?i)^apply (an |a )?", "")
                .replaceFirst("(?i) to your rod$", "");
        if (subject.isBlank() || subject.equals(name)) {
            return WIKI + "Lotus_Atoll";
        }
        return WIKI + URLEncoder.encode(subject.trim().replace(' ', '_'), StandardCharsets.UTF_8)
                .replace("%27", "'");
    }

    /** Opens {@code url} in the in-game browser; false when the browser module is off. */
    public static boolean open(String url) {
        if (url == null || !WebBrowserManager.cfg().enabled) {
            return false;
        }
        WebBrowserManager manager = WebBrowserManager.getInstance();
        manager.navigate(url);
        manager.toggleScreen();
        return true;
    }

    private static String plain(String text) {
        String stripped = ChatFormatting.stripFormatting(text);
        return stripped == null ? "" : stripped.trim();
    }
}
