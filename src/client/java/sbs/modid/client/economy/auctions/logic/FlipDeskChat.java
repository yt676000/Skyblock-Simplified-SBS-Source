/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import net.minecraft.network.chat.Component;
import sbs.modid.client.social.chat.model.ChatChannel;
import sbs.modid.client.social.chat.model.ChatTab;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * This session's chat for the AH Flip Screen, sorted by channel as it arrives. Kept apart from the
 * game's own history, which a server switch clears. At most {@value #MAX} messages; the oldest go.
 * Client thread only.
 */
public final class FlipDeskChat {

    static final int MAX = 400;
    /** How far back a stacked repeat ("... (x3)") looks for the line it replaces. */
    private static final int REPEAT_LOOKBACK = 100;
    private static final Pattern REPEAT = Pattern.compile("^(.*) \\(x\\d+\\)$");

    /** The channels the page offers, in the order of its switch. */
    public static final List<ChatTab> TABS =
            List.of(ChatTab.ALL, ChatTab.PUBLIC, ChatTab.GUILD, ChatTab.COOP, ChatTab.PARTY);

    /** One message; {@code text} is what repeats are compared by. */
    public record Entry(Component content, ChatChannel channel, String text) {
    }

    private static final FlipDeskChat INSTANCE = new FlipDeskChat();

    private final List<Entry> entries = new ArrayList<>();
    private int revision;

    FlipDeskChat() {
    }

    public static FlipDeskChat getInstance() {
        return INSTANCE;
    }

    /** One message was added to the game's chat. */
    public void onMessage(Component content) {
        if (content == null) {
            return;
        }
        String text = content.getString();
        if (text.isBlank()) {
            return;
        }
        Matcher repeat = REPEAT.matcher(text);
        if (repeat.matches()) {
            forget(repeat.group(1));
            text = repeat.group(1);
        }
        entries.add(new Entry(content, ChatChannel.of(text), text));
        while (entries.size() > MAX) {
            entries.remove(0);
        }
        revision++;
    }

    /** The chat stacks a repeat into its newest copy, so the older copy goes here as well. */
    private void forget(String text) {
        for (int i = entries.size() - 1; i >= Math.max(0, entries.size() - REPEAT_LOOKBACK); i--) {
            if (entries.get(i).text().equals(text)) {
                entries.remove(i);
                return;
            }
        }
    }

    /** Moves on every change. */
    public int revision() {
        return revision;
    }

    /** The messages one tab shows, oldest first. */
    public List<Entry> on(ChatTab tab) {
        List<Entry> out = new ArrayList<>();
        for (Entry entry : entries) {
            if (tab.accepts(entry.channel())) {
                out.add(entry);
            }
        }
        return out;
    }
}
