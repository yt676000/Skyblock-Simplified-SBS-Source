/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.util;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The item gains in a "[Sacks] +12 items. (Last 5s.)" chat message. The chat line itself only gives
 * a total; the per-item breakdown sits in the hover text of the "+12 items" segment, one line each:
 * <pre>
 * +24 Revenant Flesh (Slayer Sack)
 * -160 Enchanted Cobblestone (Mining Sack)
 * </pre>
 * Losses are skipped - only what came in is returned.
 */
public final class SackBreakdown {

    /** "+24 Revenant Flesh (Slayer Sack)". */
    private static final Pattern LINE = Pattern.compile("^\\s*([+-][\\d,]+) (.+?) \\(([^)]+)\\)\\s*$");

    private SackBreakdown() {
    }

    /**
     * Item name to amount gained, in hover order; empty for anything that is not a "[Sacks]" message
     * with a breakdown. The same hover can sit on several segments of one message, so an item seen
     * twice keeps its larger amount rather than the sum.
     */
    public static Map<String, Long> gains(Component message) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (message == null) {
            return out;
        }
        StringBuilder hover = new StringBuilder();
        collectHover(message, hover);
        for (String line : hover.toString().split("\n")) {
            Matcher m = LINE.matcher(PlainText.strip(line));
            if (!m.matches() || m.group(1).startsWith("-")) {
                continue;
            }
            long amount;
            try {
                amount = Long.parseLong(m.group(1).substring(1).replace(",", ""));
            } catch (NumberFormatException e) {
                continue;
            }
            if (amount > 0) {
                out.merge(m.group(2).trim(), amount, Math::max);
            }
        }
        return out;
    }

    private static void collectHover(Component component, StringBuilder out) {
        if (component.getStyle().getHoverEvent() instanceof HoverEvent.ShowText(Component text)) {
            out.append(text.getString()).append('\n');
        }
        for (Component sibling : component.getSiblings()) {
            collectHover(sibling, out);
        }
    }
}
