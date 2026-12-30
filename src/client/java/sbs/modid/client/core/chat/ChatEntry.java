/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.chat;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import sbs.modid.client.social.chat.logic.BetterChat;
import sbs.modid.client.social.chat.logic.ChatAccess;
import sbs.modid.client.social.chat.logic.SBSChat;

/**
 * Where a displayed chat line enters the parsers - exactly once, whichever way it reached the chat.
 *
 * <p>The parsers read a line at the HEAD of {@link ChatComponent}'s three public add methods, before
 * Better Chat restyles or hides anything at the private funnel those methods call. That missed every
 * line another mod cancels at a public method and adds again straight through the private funnel:
 * on 2026-12-02 most party lines carrying {@code x: …, y: …, z: … | Sphinx} were shown but never
 * dispatched (93 party lines shown, 68 read), so no shared rare creature was ever marked.
 *
 * <p>So the funnel reads too, but only what the public entry did not: the public entry remembers the
 * text it read, and the funnel skips a line containing that text (the same line, perhaps with a
 * prefix added on the way). Anything else at the funnel arrived some other way and is read there.
 * Better Chat's own re-added copy is never read - its original already was.
 */
public final class ChatEntry {

    /** The text the last public entry read, until the funnel has seen it. Render thread only. */
    private static String pending;

    private ChatEntry() {
    }

    /** A line at one of the public add methods; {@code server} when it came in as a server system message. */
    public static void atPublicEntry(ChatComponent chat, Component message, boolean server) {
        ChatAccess.set(chat);
        pending = message == null ? null : message.getString();
        read(message, server);
    }

    /** A line at the private funnel, before Better Chat looks at it. */
    public static void atFunnel(ChatComponent chat, Component content) {
        String readAtEntry = pending;
        pending = null;
        if (content == null || BetterChat.getInstance().reemitting()) {
            return;
        }
        if (alreadyRead(content.getString(), readAtEntry)) {
            return;
        }
        ChatAccess.set(chat);
        // Never vouched for as a server line: whoever re-added it may have changed it on the way.
        read(content, false);
    }

    /**
     * Whether the funnel's line is the one the public entry just read. An empty line proves nothing,
     * because every line contains it.
     */
    static boolean alreadyRead(String funnelText, String readAtEntry) {
        return funnelText != null && readAtEntry != null && !readAtEntry.isEmpty()
                && funnelText.contains(readAtEntry);
    }

    private static void read(Component message, boolean server) {
        // A line SBS itself is printing is output, not input: no parser reads it. Without this a
        // parser that answers a line can answer its own answer - the Sphinx solver did, recursively,
        // until the client died. See SBSChat.
        if (message == null || SBSChat.ownLineInFlight()) {
            return;
        }
        // Every parser, in its fixed order, behind its island gate and prefilter: see ChatListeners.
        ChatDispatch.dispatch(message, server);
    }
}
