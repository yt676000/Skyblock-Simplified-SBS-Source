/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.chat.command;

import sbs.modid.client.core.util.PlainText;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hypixel's answer to {@code /friend best <player>}, the only thing that puts a name on or takes it off
 * the best friend list ({@link BestFriends}).
 *
 * <p>One message with line breaks in it (captured 2026-12-27, once each way):
 * <pre>
 * ----------------------------------------------------- (53)
 * [MVP++] Name is now a best friend!      |  ... is no longer a best friend!
 * ----------------------------------------------------- (53)
 * </pre>
 *
 * <p><b>The whole shape has to match, from the first dash to the last.</b> Hypixel delivers what players
 * write through the same channel as its own messages, so the channel alone proves nothing. A player's
 * line always starts with their channel or name and cannot hold a line break, so it can never be this.
 */
public final class BestFriendLine {

    /** A name that was made ({@code added}) or is no longer a best friend. */
    public record Change(String name, boolean added) {
    }

    private static final Pattern LINE = Pattern.compile(
            "-{53}\\n(?:\\[[A-Z]{2,12}\\+{0,2}] )?([A-Za-z0-9_]{1,16}) is (now|no longer) a best friend!\\n-{53}");

    private BestFriendLine() {
    }

    /** The change a message announces, or {@code null} for every other message. */
    public static Change parse(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher matcher = LINE.matcher(PlainText.strip(raw));
        return matcher.matches() ? new Change(matcher.group(1), matcher.group(2).equals("now")) : null;
    }
}
