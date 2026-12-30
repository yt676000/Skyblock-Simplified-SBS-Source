/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.social.chat.logic;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.social.chat.model.ChestReward;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Compact Powder Chests: the reward block of a Crystal Hollows treasure chest as one line whose hover
 * lists every reward.
 *
 * <p>Captured 2026-12-28, fourteen times, all lockpicked, one message per line within about 40 ms:
 * <pre>
 * ▬▬▬ (64)
 *   CHEST LOCKPICKED
 * (empty)
 *   REWARDS
 *      Rough Sapphire Gemstone x16
 *     Gold Essence
 *     Gemstone Powder x1,361
 * ▬▬▬ (64)
 * </pre>
 * {@code LOOT CHEST COLLECTED} heads the same block in the maintainer's older logs.
 *
 * <p>It works like {@link TreeGiftLine}: nothing is held back, the block is folded when its closing bar
 * arrives, and a block with a line in it that is no reward stays as Hypixel wrote it.
 */
public final class ChestRewardLine {

    /** How far back an open block's title is looked for; the captured ones are at most eight lines. */
    public static final int LONGEST_BLOCK = 30;

    /** Bar, title, empty line and "REWARDS": what stands above the first reward. */
    private static final int HEAD = 4;

    private static final String LOCKPICKED = "CHEST LOCKPICKED";
    private static final String COLLECTED = "LOOT CHEST COLLECTED";
    private static final String SUBTITLE = "REWARDS";
    /** Rewards are indented deeper than the titles; no player message starts with spaces. */
    private static final String INDENT = "    ";
    /** A name with an optional amount. No colon, which every chat line has. */
    private static final Pattern REWARD = Pattern.compile("[^:]{1,60}");

    private ChestRewardLine() {
    }

    /** Whether a colour-stripped line is the title of a chest's reward block. */
    public static boolean isTitle(String text) {
        String line = text.trim();
        return line.equals(LOCKPICKED) || line.equals(COLLECTED);
    }

    /**
     * Whether the next line belongs to a block that has not been closed yet. Such a line is never
     * stacked: "REWARDS" reads the same in every block and would be torn out of an earlier one.
     */
    public static boolean insideBlock(List<Component> newestFirst) {
        for (Component stored : newestFirst) {
            String text = TreeGiftLine.plain(stored);
            if (TreeGiftLine.isBar(text)) {
                return false;
            }
            if (isTitle(text)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The one line for the messages above a closing bar, or {@code null} when they are not a chest's
     * reward block.
     *
     * @param newestFirst the newest messages of the chat, as stored
     * @param written     the ids of the {@link ChestReward}s to write out
     */
    public static TreeGiftLine.Folded compact(List<Component> newestFirst, Collection<String> written) {
        int open = 0;
        while (open < newestFirst.size() && !TreeGiftLine.isBar(TreeGiftLine.plain(newestFirst.get(open)))) {
            open++;
        }
        if (open >= newestFirst.size() || open < HEAD) {
            return null;
        }
        String title = TreeGiftLine.plain(newestFirst.get(open - 1));
        if (!isTitle(title) || !TreeGiftLine.plain(newestFirst.get(open - 2)).isEmpty()
                || !TreeGiftLine.plain(newestFirst.get(open - 3)).equals(SUBTITLE)) {
            return null;
        }

        MutableComponent hover = Component.empty();
        List<Component> shown = new ArrayList<>();
        int rewards = open - HEAD + 1;
        for (int i = rewards - 1; i >= 0; i--) {
            Component stored = newestFirst.get(i);
            String text = TreeGiftLine.plain(stored);
            if (!indented(stored) || !REWARD.matcher(text).matches()) {
                return null;
            }
            Component reward = TreeGiftLine.ofLength(stored, text.length());
            hover.append(i == rewards - 1 ? "" : "\n").append(reward);
            if (written != null && written.contains(ChestReward.of(text).id)) {
                shown.add(reward);
            }
        }

        MutableComponent line = Component.empty()
                .withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(hover)));
        line.append(Component.literal(title.equals(LOCKPICKED) ? "Chest Lockpicked" : "Chest Collected")
                .withStyle(ChatFormatting.GOLD));
        line.append(Component.literal(" (" + rewards + (rewards == 1 ? " reward)" : " rewards)"))
                .withStyle(ChatFormatting.YELLOW));
        String separator = " ";
        for (Component reward : shown) {
            line.append(Component.literal(separator).withStyle(ChatFormatting.GRAY)).append(reward);
            separator = ", ";
        }
        return new TreeGiftLine.Folded(line, open + 1);
    }

    private static boolean indented(Component stored) {
        return BetterChat.withoutDisplayPrefix(PlainText.strip(stored.getString())).startsWith(INDENT);
    }
}
