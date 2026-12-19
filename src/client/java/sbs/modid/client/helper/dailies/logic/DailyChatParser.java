/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies.logic;

import sbs.modid.client.helper.dailies.model.DailyTask;

import java.util.regex.Pattern;

/**
 * Chat lines that finish a daily, matched over colour-stripped text. Pure, so it is unit-tested.
 *
 * <p><b>Every pattern here is unverified.</b> None of these lines appears in any captured log (the
 * play-instance logs from 2026-07 to 2026-12 hold no Puzzler, Fetchur or faction-quest completion), so
 * they are written from the NPCs' known dialogue and kept narrow. The tab rows
 * ({@link DailyTabParser}) are the primary source and overrule chat whenever they are visible; chat
 * only fills the gap while the player is elsewhere. Lines that mention the NPCs but do not match are
 * logged by the tracker under {@code [SBS][Dailies]} so the real wording shows up.
 */
public final class DailyChatParser {

    /** Unverified: the Puzzler's reply to a solved puzzle, or to a second attempt the same day. */
    static final Pattern PUZZLER = Pattern.compile(
            "^\\[NPC] Puzzler: (?:Nice!? Here|Come back (?:tomorrow|later)).*");
    /** Unverified: Fetchur thanking you for the item, or turning you away after it. */
    static final Pattern FETCHUR = Pattern.compile(
            "^\\[NPC] Fetchur: (?:thanks thats|come back another time).*", Pattern.CASE_INSENSITIVE);
    /** Unverified: the banner when a Crimson Isle faction (daily) quest is handed in. */
    static final Pattern CRIMSON = Pattern.compile("^\\s*(?:DAILY|FACTION) QUEST COMPLETE!?.*");

    private DailyChatParser() {
    }

    /** The daily {@code line} finishes, or null. Cheap prefilters before any regex. */
    public static DailyTask match(String line) {
        if (line.startsWith("[NPC] Puzzler:")) {
            return PUZZLER.matcher(line).matches() ? DailyTask.PUZZLER : null;
        }
        if (line.startsWith("[NPC] Fetchur:")) {
            return FETCHUR.matcher(line).matches() ? DailyTask.FETCHUR : null;
        }
        if (line.contains("QUEST COMPLETE")) {
            return CRIMSON.matcher(line).matches() && !line.contains("SLAYER") ? DailyTask.CRIMSON_QUESTS : null;
        }
        return null;
    }

    /** Whether {@code line} talks about a daily without matching - worth one log line for the wording. */
    public static boolean nearMiss(String line) {
        return match(line) == null
                && (line.startsWith("[NPC] Puzzler:") || line.startsWith("[NPC] Fetchur:")
                        || line.contains("QUEST COMPLETE") && !line.contains("SLAYER"));
    }
}
