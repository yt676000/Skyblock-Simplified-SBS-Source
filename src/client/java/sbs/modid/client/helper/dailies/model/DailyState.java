/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies.model;

/**
 * What has been done today on one profile. The field names are the file format of
 * {@code daily_checklist.json}; Gson fills them, so every field keeps a default.
 *
 * <p>{@link #day} is the reset day the flags belong to ({@code DailyReset.dayKey}). A state from an
 * older day is wiped by {@link #rollTo} before anything reads or writes it, so a flag can never carry
 * over a reset.
 */
public final class DailyState {

    /** Faction quests the Crimson Isle offers per day: five {@code ✖} rows in the tab (verified). */
    public static final int CRIMSON_TOTAL = 5;

    public int schemaVersion = 1;
    public String day = "";
    public boolean puzzler;
    public boolean fetchur;
    public boolean rift;
    /** Faction quests finished today, or -1 while nothing has said so yet. */
    public int crimsonDone = -1;

    /**
     * Moves the state onto {@code today}, clearing every flag when it belonged to another day.
     *
     * @return true when something was cleared (the caller saves)
     */
    public boolean rollTo(String today) {
        if (today.equals(day)) {
            return false;
        }
        day = today;
        puzzler = false;
        fetchur = false;
        rift = false;
        crimsonDone = -1;
        return true;
    }

    /** Whether {@code task} is finished today. Bingo is not stored here and answers false. */
    public boolean done(DailyTask task) {
        return switch (task) {
            case PUZZLER -> puzzler;
            case FETCHUR -> fetchur;
            case RIFT -> rift;
            case CRIMSON_QUESTS -> crimsonDone >= CRIMSON_TOTAL;
            case BINGO -> false;
        };
    }

    /**
     * Sets a yes/no task. Crimson and Bingo are counts and are ignored here.
     *
     * @return true when the value changed
     */
    public boolean set(DailyTask task, boolean value) {
        boolean before = done(task);
        switch (task) {
            case PUZZLER -> puzzler = value;
            case FETCHUR -> fetchur = value;
            case RIFT -> rift = value;
            default -> {
                return false;
            }
        }
        return before != value;
    }

    /**
     * Sets today's faction-quest count, clamped to 0..5.
     *
     * @return true when the value changed
     */
    public boolean setCrimson(int count) {
        int clamped = Math.max(0, Math.min(CRIMSON_TOTAL, count));
        if (clamped == crimsonDone) {
            return false;
        }
        crimsonDone = clamped;
        return true;
    }
}
