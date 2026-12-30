/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.splits.model;

import sbs.modid.client.dungeons.floorseven.logic.FloorSevenPhaseTimer.Phase;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The sections of one floor's run, in order, each with the chat line that starts it.
 *
 * <p>Every floor opens the same way (blood door, blood room, portal) and then has its boss's own
 * parts. A boss's first line of any wording ends the portal section, since only the floor's own boss
 * is matched: the Watcher summons bosses of earlier floors, and those talk too. Parts within a fight
 * have to be told apart by what is said, except on floor 7, where each part has its own speaker.
 *
 * <p>Verified against a recorded F3 run (2026-12-29): the run start, the blood door, "You have proven
 * yourself", all lines of The Professor and the end of the run. The boss lines of the other floors
 * come from the community wikis and have not been seen in game; see
 * {@code docs/features/dungeon-splits.md}.
 */
public record SplitPlan(String floor, List<Section> sections, Pattern end) {

    /**
     * @param id    stored with the best times, never shown and never renamed
     * @param start the line that starts the section; {@code null} for the first, which starts with the run
     * @param jump  whether the line may start the section although an earlier one was not seen. False
     *              where only the speaker is matched, because a boss may be heard before his own part
     */
    public record Section(String id, String name, Pattern start, boolean jump) {
    }

    private static final String BOSS = "^\\s*\\[BOSS\\] ";
    private static final Pattern BLOOD_OPENED = Pattern.compile(
            "^\\s*(?:The BLOOD DOOR has been opened|\\[BOSS\\] The Watcher:)");
    private static final Pattern BLOOD_CLEARED = Pattern.compile(
            BOSS + "The Watcher: You have proven yourself");

    /** The plan for a floor label as {@code DungeonStateManager} spells it, or {@code null}. */
    public static SplitPlan of(char type, int number) {
        if (type == 'E') {
            // The Watcher is the Entrance's boss: nothing follows his room.
            return new SplitPlan("E", List.of(
                    new Section("blood_open", "Blood Open", null, true),
                    new Section("watcher", "The Watcher", BLOOD_OPENED, true)), BLOOD_CLEARED);
        }
        if (type != 'F' && type != 'M') {
            return null;
        }
        List<Section> sections = new ArrayList<>();
        sections.add(new Section("blood_open", "Blood Open", null, true));
        sections.add(new Section("blood_clear", "Blood Clear", BLOOD_OPENED, true));
        sections.add(new Section("portal", "Portal Entry", BLOOD_CLEARED, true));
        switch (number) {
            case 1 -> {
                sections.add(speaks("bonzo", "Bonzo", "Bonzo"));
                sections.add(says("bonzo_revived", "Bonzo Revived", "Bonzo",
                        "(?:Oh I.m dead|Hoho, looks like you killed me)"));
            }
            case 2 -> {
                sections.add(speaks("undeads", "Scarf's Undeads", "Scarf"));
                sections.add(says("scarf", "Scarf", "Scarf", "Those toys are not strong enough"));
            }
            case 3 -> {
                sections.add(speaks("guardians", "Guardians", "The Professor"));
                sections.add(says("professor", "The Professor", "The Professor",
                        "Oh\\? You found my Guardians. one weakness"));
                sections.add(says("professor_guardian", "Transformed Professor", "The Professor",
                        "I see\\. You have forced me to use my ultimate technique"));
            }
            case 4 -> sections.add(speaks("thorn", "Thorn", "Thorn"));
            // The speaker may carry the colour name of the Livid that talks.
            case 5 -> sections.add(speaks("livid", "Livid", "(?:\\w+ )?Livid"));
            case 6 -> {
                sections.add(speaks("terracottas", "Terracottas", "Sadan"));
                sections.add(says("giants", "Giants", "Sadan", "ENOUGH!"));
                sections.add(says("sadan", "Sadan", "Sadan", "You did it\\. I understand now"));
            }
            case 7 -> {
                for (Phase phase : Phase.values()) {
                    if (phase == Phase.DRAGONS && type != 'M') {
                        continue;
                    }
                    sections.add(new Section(phase.name().toLowerCase(java.util.Locale.ROOT), phase.label(),
                            Pattern.compile(BOSS + phase.speaker() + ":"), phase == Phase.MAXOR));
                }
            }
            default -> {
                return null;
            }
        }
        return new SplitPlan(type + String.valueOf(number), List.copyOf(sections), null);
    }

    private static Section speaks(String id, String name, String speaker) {
        return new Section(id, name, Pattern.compile(BOSS + speaker + ":"), true);
    }

    private static Section says(String id, String name, String speaker, String line) {
        return new Section(id, name, Pattern.compile(BOSS + speaker + ": " + line), true);
    }

    /** The section {@code line} starts for a run that is in section {@code current}, or -1. */
    public int startedBy(String line, int current) {
        for (int i = sections.size() - 1; i > current; i--) {
            Section section = sections.get(i);
            if ((section.jump() || i == current + 1) && section.start().matcher(line).find()) {
                return i;
            }
        }
        return -1;
    }
}
