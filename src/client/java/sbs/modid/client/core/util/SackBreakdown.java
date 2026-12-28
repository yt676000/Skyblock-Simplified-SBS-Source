/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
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
 * {@link #gains} returns only what came in, {@link #changes} the net of both.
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
        return read(message, '+');
    }

    /** Item name to net change (gained minus lost), items that came out even left out. */
    public static Map<String, Long> changes(Component message) {
        Map<String, Long> out = gains(message);
        read(message, '-').forEach((name, lost) -> out.merge(name, -lost, Long::sum));
        out.values().removeIf(change -> change == 0);
        return out;
    }

    private static Map<String, Long> read(Component message, char sign) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (message == null) {
            return out;
        }
        StringBuilder hover = new StringBuilder();
        collectHover(message, hover);
        for (String line : hover.toString().split("\n")) {
            Matcher m = LINE.matcher(PlainText.strip(line));
            if (!m.matches() || m.group(1).charAt(0) != sign) {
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
