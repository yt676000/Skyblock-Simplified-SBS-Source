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
import java.util.Locale;
import java.util.Map;

/**
 * Practical "what / where" hints on the Lotus Atoll chapter tasks ("Lotus Atoll" and
 * "Lotus Atoll ➜ Chapter N" menus). Hypixel's own task text often just names the goal; this appends
 * where to go and what to bring.
 *
 * <p>Source: hypixelskyblock.minecraft.wiki/w/Lotus_Atoll, /w/Seashine, /w/Flipflopper, /w/Tewtil
 * (unverified in game, 2026-12-03). Called from {@code PriceTooltipMixin}'s single {@code RETURN}
 * handler, like {@link TrophyFrogTooltip}.
 */
public final class LotusAtollTaskTooltip {

    private static final int HEADER = 0x55FFFF;
    private static final int BODY = 0xAAAAAA;
    private static final int WRAP = 44;

    /** Keyed by {@link #key} of the task title. */
    private static final Map<String, String> HINTS = Map.ofEntries(
            hint("Talk to Researcher Ribery", "Ribery stands on the Lotus Atoll and takes your Trophy Frogs in exchange for Lotus."),
            hint("Catch a BRONZE Trophy Frog", "Fish anywhere on the Lotus Atoll; about 73% of Trophy Frogs come out Bronze. Common Frog is the easiest."),
            hint("Catch an Atoll Croaker", "Common sea creature: just fish in the Lotus Atoll water."),
            hint("Talk to Researcher Lily", "Lily is on the Lotus Atoll and explains the Reality Hopper (Wormholes)."),
            hint("Talk to Researcher Tina", "Tina is on the Lotus Atoll; she explains that Trophy Chance raises your Trophy Frog odds."),
            hint("Catch a SILVER Trophy Frog", "About 1 in 4 Trophy Frogs is Silver; keep fishing on the Atoll."),
            hint("Catch a Bullfrog", "Wear a Red Sweater while fishing on the Lotus Atoll (5% roll)."),
            hint("Hunt a Lotusfish", "Throw a Fishing Net at a Lotusfish swimming in the Atoll water. First net: David Hunterborough, Moonglade Marsh."),
            hint("Hunt a Lotum", "Lotums jump between the lotus flowers; punch one 4 times (3 with Frog Legs)."),
            hint("Catch a Lotus Guardian", "Uncommon sea creature: fish in the Lotus Atoll water."),
            hint("Catch a gorF", "Rare sea creature: fish in the Lotus Atoll water."),
            hint("Craft Froggles", "Unlocks at Lotus Collection I. Wear them to see Wormholes."),
            hint("Reach Lotus Collection II", "Donate Trophy Frogs to Researcher Ribery for Lotus; rarer and higher tiers give more."),
            hint("Talk to Researcher Kay", "Kay is on the Lotus Atoll."),
            hint("Craft Silver Froggles", "Unlocks at Lotus Collection IV; upgrade of Froggles."),
            hint("Catch a Reality Hopper", "Wear Froggles to see Wormholes, then fish inside one (10% roll)."),
            hint("Explode a Lily Pad", "Punch Lily Pads together in the Atoll water; they merge and explode at size 8. Gives the Exploding Frog."),
            hint("Catch a Drowned Captain", "Epic sea creature: fish in the Lotus Atoll water."),
            hint("Hunt a Tewtil", "Turtle-like critter in the water (Tewtil Tunnel, Lotus Eater's Cave). Feed it 3 Bronze/Silver Trophy Frogs until it explodes."),
            hint("Reach Lotus Collection IV", "Donate Trophy Frogs to Researcher Ribery for Lotus."),
            hint("Talk to Researcher Timmy", "Timmy is on the Lotus Atoll and tells you when it rains next."),
            hint("Catch a Wetlands Frog", "Fish while it rains on the Atoll; Researcher Timmy has the forecast."),
            hint("Catch a Sea Frog", "Fish while you are underwater."),
            hint("Catch a Tree Frog", "Fish while standing on leaves."),
            hint("Catch a Cave Frog", "Fish in the Lotus Eater's Cave."),
            hint("Catch a Highlands Frog", "Fish in the Lotus Highlands."),
            hint("Hunt a Flipflopper", "50% chance to spawn from an Exploding Lily Pad (dolphin-like). Needs a Medium Fishing Net or better."),
            hint("Catch all 12 unique BRONZE Trophy Frogs", "Hover the frogs in the Trophy Frogs menu for each catch condition; claim at Researcher Ribery."),
            hint("Catch a Puddle Jumper", "Legendary sea creature on the Lotus Atoll; fly around the Atoll while fishing. It drops the Puddle Jumper frog."),
            hint("Donate a Frogcoin", "Throw a Frogcoin into the water of the Lotus Eater's Cave; the Blessing lets you catch Blessed Frogs."),
            hint("Reach Lotus Collection VI", "Donate Trophy Frogs to Researcher Ribery for Lotus."),
            hint("Craft Golden Froggles", "Unlocks at Lotus Collection VII; upgrade of Silver Froggles."),
            hint("Catch a GOLD Trophy Frog", "About 1 in 50 catches; every 101st catch of a species is guaranteed Gold."),
            hint("Catch all 12 unique SILVER Trophy Frogs", "Hover the frogs in the Trophy Frogs menu for each catch condition; claim at Researcher Ribery."),
            hint("Hunt a Seashine", "25% chance to spawn from an Exploding Lily Pad. Needs a Medium Fishing Net or better."),
            hint("Reach Lotus Collection VII", "Donate Trophy Frogs to Researcher Ribery for Lotus."),
            hint("Apply a Puddle Jumper Hook to Your Rod", "Craft the hook at Lotus Collection VIII, then apply it at Roddy in the Backwater Bayou."),
            hint("Apply a Trophy Line to Your Rod", "Talk to Roddy in the Backwater Bayou to apply the Trophy Line."),
            hint("Catch a DIAMOND Trophy Frog", "About 1 in 500 catches; every 601st catch of a species is guaranteed Diamond. Diamond Froggles help."),
            hint("Catch a Frog Prince", "Mythic sea creature, the rarest on the Lotus Atoll. Keep fishing the Atoll water."),
            hint("Catch all 12 unique GOLD Trophy Frogs", "Claim at Researcher Ribery once every species is Gold or better."),
            hint("Reach Lotus Collection IX", "Donate Trophy Frogs to Researcher Ribery for Lotus."),
            hint("Craft a Diamond Lotus", "Craft it from Lotus (recipe unlocks with the Lotus Collection)."),
            hint("Craft Diamond Froggles", "Unlocks at Lotus Collection XI; raises Gold and Diamond Trophy Frog odds."),
            hint("Catch all 12 unique DIAMOND Trophy Frogs", "Claim at Researcher Ribery once every species is Diamond."),
            hint("Reach Lotus Collection XI", "Donate Trophy Frogs to Researcher Ribery for Lotus."));

    private LotusAtollTaskTooltip() {
    }

    /** {@code lines} with the task hint appended, or the same list when there is nothing to add. */
    public static List<Component> decorate(List<Component> lines, ItemStack stack) {
        if (lines == null || lines.isEmpty() || stack == null || stack.isEmpty()) {
            return lines;
        }
        if (!(GuiStateManager.getInstance().getCurrentScreen()
                instanceof AbstractContainerScreen<?> screen)) {
            return lines;
        }
        String title = screen.getTitle() == null ? "" : plain(screen.getTitle().getString());
        if (!title.startsWith("Lotus Atoll")) {
            return lines;
        }
        String hint = HINTS.get(key(plain(stack.getHoverName().getString())));
        if (hint == null) {
            return lines;
        }
        List<Component> out = new ArrayList<>(lines);
        out.add(Component.empty());
        out.add(text("SBS Hint", HEADER));
        for (String line : wrap(hint)) {
            out.add(text("  " + line, BODY));
        }
        out.add(text("Shift-click to open the wiki", 0x555555));
        return out;
    }

    private static Map.Entry<String, String> hint(String task, String text) {
        return Map.entry(key(task), text);
    }

    /** Lower-case letters and digits only, so case and punctuation differences still match. */
    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static List<String> wrap(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > WRAP) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            out.add(line.toString());
        }
        return out;
    }

    private static String plain(String text) {
        String stripped = ChatFormatting.stripFormatting(text);
        return stripped == null ? "" : stripped.trim();
    }

    private static Component text(String content, int color) {
        return Component.literal(content).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(color)));
    }
}
