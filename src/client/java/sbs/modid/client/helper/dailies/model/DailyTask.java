/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies.model;

/** One row of the Daily Checklist card, in the order the card lists them. */
public enum DailyTask {
    CRIMSON_QUESTS("Crimson Quests"),
    PUZZLER("Puzzler"),
    FETCHUR("Fetchur"),
    RIFT("Rift visit"),
    BINGO("Bingo goals");

    public final String label;

    DailyTask(String label) {
        this.label = label;
    }
}
