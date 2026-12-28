/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.mining.dwarven.logic;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the Mithril Gourmand's zone out of its start announcement.
 *
 * <p>The announcement comes as separate chat lines: {@code MITHRIL GOURMAND STARTED!}, the task
 * wrapped over two lines, then {@code Go to Rampart's Quarry (or talk to Garry)}. The last one is the
 * only line with the zone in one piece, and other mining events may well use the same words, so it
 * only counts shortly after the start line. Captured 2026, see docs/features/dwarven-helpers.md.
 */
public final class GourmandLines {

    public enum Kind { NONE, ZONE, ENDED }

    public record Reading(Kind kind, String zone) {
        static final Reading NONE = new Reading(Kind.NONE, "");
    }

    private static final Pattern GO_TO = Pattern.compile("^Go to (?:the )?(.{3,40}?) \\(or talk to Garry\\)$");
    private static final long ANNOUNCEMENT_MS = 5_000L;

    /** When the start line was seen, or -1 while no announcement is being read. */
    private long startedAt = -1;

    /** One chat message without colour codes; it may hold several lines. */
    public Reading read(String plain, long now) {
        Reading reading = Reading.NONE;
        for (String raw : plain.split("\n")) {
            String line = raw.trim();
            if (line.equals("MITHRIL GOURMAND STARTED!")) {
                startedAt = now;
            } else if (line.equals("MITHRIL GOURMAND ENDED!")) {
                startedAt = -1;
                reading = new Reading(Kind.ENDED, "");
            } else if (startedAt >= 0 && now - startedAt <= ANNOUNCEMENT_MS) {
                Matcher matcher = GO_TO.matcher(line);
                if (matcher.matches()) {
                    startedAt = -1;
                    reading = new Reading(Kind.ZONE, matcher.group(1));
                }
            }
        }
        return reading;
    }

    public void reset() {
        startedAt = -1;
    }
}
