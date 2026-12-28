/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.mining.dwarven.logic;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What Fetchur is asking for, from the riddle he says in chat.
 *
 * <p>The riddle decides, never the calendar: the twelve requests rotate daily, but reading his own
 * line cannot be wrong about the day or the time zone. Sources and status: docs/features/dwarven-helpers.md.
 */
public final class FetchurRiddle {

    private static final Pattern LINE = Pattern.compile("^\\[NPC] Fetchur: (?:its|theyre) ([a-zA-Z, \\-]+)$");

    private static final Map<String, String> ANSWERS = Map.ofEntries(
            Map.entry("yellow and see through", "20x Yellow Stained Glass"),
            Map.entry("circular and sometimes moves", "1x Compass"),
            Map.entry("expensive minerals", "20x Mithril"),
            Map.entry("useful during celebrations", "1x Firework Rocket"),
            Map.entry("hot and gives energy", "1x Cheap, Decent or Black Coffee"),
            Map.entry("tall and can be opened", "1x Wooden Door or Iron Door"),
            Map.entry("brown and fluffy", "3x Rabbit's Foot"),
            Map.entry("explosive but more than usual", "1x Superboom TNT"),
            Map.entry("wearable and grows", "1x Pumpkin"),
            Map.entry("shiny and makes sparks", "1x Flint and Steel"),
            Map.entry("green and some dudes trade stuff for it", "50x Emerald"),
            Map.entry("red and soft", "50x Red Wool"));

    private FetchurRiddle() {
    }

    /** The riddle in a chat line without colour codes, or {@code null} for any other line. */
    static String riddle(String plain) {
        Matcher matcher = LINE.matcher(plain.trim());
        return matcher.matches() ? matcher.group(1).trim().toLowerCase(Locale.ROOT) : null;
    }

    /** Amount and item for a riddle, or {@code null} when it is not one of the known twelve. */
    static String answer(String riddle) {
        return ANSWERS.get(riddle);
    }

    static int size() {
        return ANSWERS.size();
    }
}
