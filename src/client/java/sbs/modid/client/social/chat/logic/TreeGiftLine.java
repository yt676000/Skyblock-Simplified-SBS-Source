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
import net.minecraft.network.chat.Style;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.social.chat.model.TreeGiftReward;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compact Tree Gifts: the six messages of a tree gift as one line that keeps the gift's hover.
 *
 * <p>Captured 2026-12-27, twice, both from a Fig Tree cut to 100%. Six messages within about 25 ms:
 * <pre>
 * ▬▬▬ (64)
 *                                  TREE GIFT
 * (empty)
 *                  You helped cut 100% of the Fig Tree.
 *                        +5 rewards gained! (hover)
 * ▬▬▬ (64)
 * </pre>
 *
 * <p><b>Nothing is held back.</b> The lines are shown as they arrive. Only when the closing bar comes
 * in and the five messages right above it are exactly these does {@link BetterChat} take them out and
 * write one line instead. So there is no timer and no waiting line to lose, and every other box drawn
 * with the same bar is never touched.
 *
 * <p><b>Two extras are known</b>, both quoted by a tester on 2026-12-27 without their colours or hover:
 * an empty line, "BONUS GIFT" and "Stretching Sticks (10%)", or "A Phanflare fell from the Tree!", both
 * after the rewards line. They are always written out, in the look and with the hover they were sent
 * with. A small share of the tree can earn nothing: "+0 rewards gained!", without "(hover)" (quoted
 * 2026-12-29). Any other line this class has not been shown yet leaves the gift as Hypixel wrote it.
 */
public final class TreeGiftLine {

    /** How many messages the plain gift has above its closing bar, the opening bar included. */
    private static final int PLAIN = 5;

    /** How far back an open gift's title is looked for; the known ones are at most nine lines. */
    public static final int LONGEST_GIFT = 20;

    private static final Pattern BAR = Pattern.compile("▬{64}");
    private static final Pattern CUT = Pattern.compile("You helped cut (\\d{1,3}(?:\\.\\d+)?%) of the ([A-Za-z' ]+)\\.");
    private static final Pattern REWARDS = Pattern.compile("(\\+(\\d{1,4}) rewards? gained!)(?: \\(hover\\))?");
    private static final String TITLE = "TREE GIFT";
    private static final String BONUS_TITLE = "BONUS GIFT";
    /**
     * A bonus with its chance: "Stretching Sticks (10%)", "Enchanted Book (First Impression I) (0.25%)".
     * No colon, which every chat line has.
     */
    private static final Pattern BONUS = Pattern.compile("[^:]+ \\(\\d{1,3}(?:\\.\\d+)?%\\)");
    private static final Pattern FALLEN = Pattern.compile("An? [A-Za-z' -]+ fell from the Tree!");

    /** The line that replaces a gift or a chest's block, and how many of the newest messages it stands for. */
    public record Folded(Component line, int messages) {
    }

    private TreeGiftLine() {
    }

    /** Whether a colour-stripped line is the bar a gift opens and closes with. */
    public static boolean isBar(String text) {
        return BAR.matcher(text.trim()).matches();
    }

    /**
     * Whether a colour-stripped line is one of a gift's worded lines. The compactor leaves those alone
     * while gifts are compacted: stacking would tear them out of an earlier gift that stayed whole.
     */
    public static boolean isGiftText(String text) {
        String line = text.trim();
        return line.equals(TITLE) || CUT.matcher(line).matches() || REWARDS.matcher(line).matches();
    }

    /**
     * Whether the next line belongs to a gift that has not been closed yet. Such a line is never
     * stacked, known or not: a bonus line stacked out of an earlier gift leaves a hole in that one.
     */
    public static boolean insideGift(List<Component> newestFirst) {
        for (Component stored : newestFirst) {
            String text = plain(stored);
            if (isBar(text)) {
                return false;
            }
            if (text.equals(TITLE)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The one line for the messages above a closing bar, or {@code null} when they are not a gift: the
     * plain gift from its opening bar on, then nothing but known extras.
     *
     * @param newestFirst the newest messages of the chat, as stored
     * @param written     the ids of the {@link TreeGiftReward}s to write out
     */
    public static Folded compact(List<Component> newestFirst, Collection<String> written) {
        int open = 0;
        while (open < newestFirst.size() && open < LONGEST_GIFT && !isBar(plain(newestFirst.get(open)))) {
            open++;
        }
        if (open >= newestFirst.size() || open < PLAIN - 1 || open >= LONGEST_GIFT
                || !plain(newestFirst.get(open - 1)).equals(TITLE)
                || !plain(newestFirst.get(open - 2)).isEmpty()) {
            return null;
        }
        Component rewardLine = newestFirst.get(open - 4);
        Matcher cut = CUT.matcher(plain(newestFirst.get(open - 3)));
        Matcher rewards = REWARDS.matcher(plain(rewardLine));
        if (!cut.matches() || !rewards.matches()) {
            return null;
        }
        List<Component> extras = extras(newestFirst.subList(0, open - 4));
        if (extras == null) {
            return null;
        }
        HoverEvent.ShowText hover = hoverOf(rewardLine);
        if (hover == null && Integer.parseInt(rewards.group(2)) != 0) {
            return null;   // the rewards would be gone for good
        }
        String count = rewards.group(1).replace(" gained!", "");
        MutableComponent line = Component.empty();
        if (hover != null) {
            line.withStyle(style -> style.withHoverEvent(hover));
        }
        line.append(Component.literal("Tree Gift: ").withStyle(ChatFormatting.DARK_GREEN));
        line.append(Component.literal(cut.group(2) + " " + cut.group(1)).withStyle(ChatFormatting.GREEN));
        line.append(Component.literal(" (" + count + ")").withStyle(ChatFormatting.YELLOW));
        String separator = " ";
        for (Component reward : hover == null ? List.<Component>of() : lines(hover.value())) {
            String text = PlainText.strip(reward.getString()).trim();
            if (text.isEmpty() || written == null || !written.contains(TreeGiftReward.of(text).id)) {
                continue;
            }
            line.append(Component.literal(separator).withStyle(ChatFormatting.GRAY)).append(reward);
            separator = ", ";
        }
        for (Component extra : extras) {
            line.append(extra);
        }
        return new Folded(line, open + 1);
    }

    /**
     * What to write out for the lines below the rewards, oldest first, or {@code null} when one of them
     * is not known. A bonus title without a bonus under it is not known either.
     */
    private static List<Component> extras(List<Component> newestFirst) {
        List<Component> out = new ArrayList<>();
        boolean bonus = false;
        int bonuses = 0;
        for (int i = newestFirst.size() - 1; i >= 0; i--) {
            Component stored = newestFirst.get(i);
            String text = plain(stored);
            if (text.isEmpty()) {
                continue;
            }
            if (text.equals(BONUS_TITLE)) {
                bonus = true;
            } else if (bonus && BONUS.matcher(text).matches()) {
                MutableComponent piece = Component.empty();
                piece.append(bonuses++ == 0 ? Component.literal(" BONUS: ").withStyle(ChatFormatting.GOLD)
                        : Component.literal(", ").withStyle(ChatFormatting.GRAY));
                out.add(piece.append(ofLength(stored, text.length())));
            } else if (FALLEN.matcher(text).matches()) {
                out.add(Component.literal(" ").append(ofLength(stored, text.length())));
            } else {
                return null;
            }
        }
        return bonus && bonuses == 0 ? null : out;
    }

    /**
     * The words of a stored line without padding, timestamp or mention mark, each part in the look and
     * with the hover it was sent with.
     *
     * @param visible how many characters the words have, colour codes not counted
     */
    static Component ofLength(Component stored, int visible) {
        int end = PlainText.strip(stored.getString()).stripTrailing().length();
        int start = end - visible;
        MutableComponent out = Component.empty();
        int[] at = {0};
        stored.visitUnbounded((style, part) -> {
            StringBuilder kept = new StringBuilder();
            for (int i = 0; i < part.length(); i++) {
                if (part.charAt(i) == ChatFormatting.PREFIX_CODE && i + 1 < part.length()) {
                    kept.append(part, i, i + 2);   // a colour code is no character of the words
                    i++;
                    continue;
                }
                if (at[0] >= start && at[0] < end) {
                    kept.append(part.charAt(i));
                }
                at[0]++;
            }
            if (!PlainText.strip(kept.toString()).isEmpty()) {
                out.append(Component.literal(kept.toString()).withStyle(style));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    /** A stored message's words: no colours, no timestamp or mention mark of ours, no padding. */
    static String plain(Component stored) {
        return BetterChat.withoutDisplayPrefix(PlainText.strip(stored.getString())).trim();
    }

    private static HoverEvent.ShowText hoverOf(Component message) {
        return message.visitUnbounded((style, text) -> style.getHoverEvent() instanceof HoverEvent.ShowText shown
                ? Optional.of(shown) : Optional.empty(), Style.EMPTY).orElse(null);
    }

    /** A text with line breaks as one component per line, each part in its own colour. */
    private static List<Component> lines(Component text) {
        List<Component> lines = new ArrayList<>();
        MutableComponent[] current = {Component.empty()};
        text.visitUnbounded((style, part) -> {
            String[] pieces = part.split("\n", -1);
            for (int i = 0; i < pieces.length; i++) {
                if (i > 0) {
                    lines.add(current[0]);
                    current[0] = Component.empty();
                }
                if (!pieces[i].isEmpty()) {
                    // The line's own hover must win, so only the look is taken over.
                    current[0].append(Component.literal(pieces[i])
                            .withStyle(style.withHoverEvent(null).withClickEvent(null)));
                }
            }
            return Optional.empty();
        }, Style.EMPTY);
        lines.add(current[0]);
        return lines;
    }
}
