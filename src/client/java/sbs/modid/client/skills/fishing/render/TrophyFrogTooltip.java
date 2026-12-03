/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.render;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.api.GuiStateManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Catch conditions in the "Trophy Frogs" and "Trophy Fish" menus, also for entries not discovered yet.
 *
 * <p>Hypixel hides the condition of an undiscovered frog behind "???" under "How to Catch". This
 * replaces that line with the known condition, and appends one when the lore has no "How to Catch"
 * section at all. A frog whose real condition is already shown is left alone.
 *
 * <p>Source: hypixelskyblock.minecraft.wiki/w/Trophy_Frogs and /w/Trophy_Fish (unverified in game,
 * 2026-12-03, except Vanille: rod parts, reforge and gems do not block it, confirmed 2026-12-01).
 * Called from {@code PriceTooltipMixin}'s single {@code RETURN} handler, like the Critterdex hints.
 */
public final class TrophyFrogTooltip {

    private static final int LABEL = 0x5555FF;
    private static final int BODY = 0xAAAAAA;

    private static final Map<String, String> HOW_TO = Map.ofEntries(
            Map.entry("Common Frog", "Caught anywhere on the Lotus Atoll."),
            Map.entry("Exploding Frog", "Combine Lily Pads until they explode."),
            Map.entry("Leap Frog", "Caught while midair."),
            Map.entry("Wetlands Frog", "Caught while it is raining."),
            Map.entry("Reality Hopper", "Caught inside a Wormhole."),
            Map.entry("Blessed Frog", "Caught with a Blessing active (throw a Frogcoin into the water of the Lotus Eater's Cave)."),
            Map.entry("Bullfrog", "Caught while wearing a Red Sweater."),
            Map.entry("Sea Frog", "Caught while underwater."),
            Map.entry("Cave Frog", "Caught in the Lotus Eater's Cave."),
            Map.entry("Highlands Frog", "Caught in the Lotus Highlands."),
            Map.entry("Tree Frog", "Caught while standing on leaves."),
            Map.entry("Puddle Jumper", "Dropped by the Puddle Jumper sea creature (fly around the Lotus Atoll)."));

    /** Trophy Fish (Crimson Isle), keyed by {@link #key}: the wiki hyphenates "Obfuscated-1". */
    private static final Map<String, String> FISH_HOW_TO = Map.ofEntries(
            Map.entry(key("Blobfish"), "Caught anywhere."),
            Map.entry(key("Gusher"), "Caught in the Blazing Volcano 10-15 minutes after an eruption."),
            Map.entry(key("Obfuscated 1"), "Caught with Corrupted Bait, or dropped by Corrupted sea creatures."),
            Map.entry(key("Steaming-Hot Flounder"), "Caught in the Blazing Volcano with the bobber within 2 blocks of a geyser."),
            Map.entry(key("Sulphur Skitter"), "Caught within 4 blocks of Sulphur Ore."),
            Map.entry(key("Flyfish"), "Caught in the Blazing Volcano with the bobber at least 8 blocks below you."),
            Map.entry(key("Obfuscated 2"), "Caught using Obfuscated 1 as bait."),
            Map.entry(key("Slugfish"), "Caught after the bobber has been out for at least 20 seconds."),
            Map.entry(key("Lavahorse"), "Caught anywhere."),
            Map.entry(key("Mana Ray"), "Caught while you have at least 1200 Mana."),
            Map.entry(key("Obfuscated 3"), "Caught using Obfuscated 2 as bait."),
            Map.entry(key("Vanille"), "Caught with a Starter Lava Rod without enchantments (reforge, gems, rod parts are fine)."),
            Map.entry(key("Volcanic Stonefish"), "Caught in the Blazing Volcano."),
            Map.entry(key("Karate Fish"), "Caught in the Dojo."),
            Map.entry(key("Moldfin"), "Caught in the Mystic Marsh or Scarleton."),
            Map.entry(key("Skeleton Fish"), "Caught in the Burning Desert or Dragontail."),
            Map.entry(key("Soul Fish"), "Caught in the Stronghold."),
            Map.entry(key("Golden Fish"), "Surfaces after 8 minutes of continuous fishing; hook it until it is weak, then reel in."));

    private TrophyFrogTooltip() {
    }

    /** {@code lines} with the catch condition filled in, or the same list when nothing changes. */
    public static List<Component> decorate(List<Component> lines, ItemStack stack) {
        if (lines == null || lines.isEmpty() || stack == null || stack.isEmpty()) {
            return lines;
        }
        if (!(GuiStateManager.getInstance().getCurrentScreen()
                instanceof AbstractContainerScreen<?> screen)) {
            return lines;
        }
        String title = screen.getTitle() == null ? "" : plain(screen.getTitle().getString());
        String name = plain(stack.getHoverName().getString());
        String hint;
        if (title.startsWith("Trophy Frogs")) {
            hint = HOW_TO.get(name);
        } else if (title.startsWith("Trophy Fish")) {
            hint = FISH_HOW_TO.get(key(name));
        } else {
            return lines;
        }
        if (hint == null) {
            return lines;
        }

        for (int i = 0; i < lines.size(); i++) {
            if (!plain(lines.get(i).getString()).equalsIgnoreCase("How to Catch")) {
                continue;
            }
            if (i + 1 < lines.size() && plain(lines.get(i + 1).getString()).equals("???")) {
                List<Component> out = new ArrayList<>(lines);
                out.set(i + 1, text("  " + hint, BODY));
                return out;
            }
            return lines;   // condition already shown by the game
        }

        List<Component> out = new ArrayList<>(lines);
        out.add(Component.empty());
        out.add(text("How to Catch", LABEL));
        out.add(text("  " + hint, BODY));
        return out;
    }

    /** Lower-case letters and digits only, so "Obfuscated-1" and "Obfuscated 1" match. */
    private static String key(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String plain(String text) {
        String stripped = ChatFormatting.stripFormatting(text);
        return stripped == null ? "" : stripped.trim();
    }

    private static Component text(String content, int color) {
        return Component.literal(content).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(color)));
    }
}
