/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.chat.command;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import sbs.modid.client.core.util.PlainText;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One page of Hypixel's answer to {@code /friend list best}, typed by the player (captured 2026-12-28).
 *
 * <p>One message: 53 dashes, "Best Friends (Page 1 of 1)", a line per friend, 53 dashes. A friend's line
 * shows their nickname ("Nick* is currently offline"), so the name is taken from its hover text, "Click
 * here to view Name's profile". As with {@link BestFriendLine}, the whole shape has to match; besides, no
 * player can send a line with a hover text and a click command in it.
 */
public final class BestFriendList {

    private static final Pattern PAGE = Pattern.compile(
            "-{53}\\n *(?:<< *)?Best Friends \\(Page \\d+ of \\d+\\) *(?:>> *)?\\n.*\\n-{53}", Pattern.DOTALL);
    private static final Pattern PROFILE = Pattern.compile("Click here to view ([A-Za-z0-9_]{1,16})'s profile");

    private BestFriendList() {
    }

    /** The names on the page, or an empty list for every other message. */
    public static List<String> names(Component message) {
        List<String> names = new ArrayList<>();
        if (message == null || !PAGE.matcher(PlainText.strip(message.getString())).matches()) {
            return names;
        }
        for (Component part : message.getSiblings()) {
            if (part.getStyle().getClickEvent() instanceof ClickEvent.RunCommand click
                    && click.command().startsWith("/viewprofile ")
                    && part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText hover) {
                Matcher matcher = PROFILE.matcher(PlainText.strip(hover.value().getString()));
                if (matcher.find()) {
                    names.add(matcher.group(1));
                }
            }
        }
        return names;
    }
}
