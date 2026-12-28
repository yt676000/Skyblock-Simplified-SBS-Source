/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.chat.model;

/**
 * The rewards of a tree gift a player can have written out in the compact line. The id is the config
 * value and must never change; {@link #label} is the name as the gift's own hover writes it.
 */
public enum TreeGiftReward {
    FOREST_ESSENCE("forest_essence", "Forest Essence"),
    FORAGING_EXPERIENCE("foraging_experience", "Foraging Experience"),
    HOTF_EXPERIENCE("hotf_experience", "HOTF Experience"),
    TENDER_WOOD("tender_wood", "Tender Wood"),
    FOREST_WHISPERS("forest_whispers", "Forest Whispers"),
    /** Every reward that is none of the above, a rare one among them. */
    OTHER("other", "Everything Else");

    public final String id;
    public final String label;

    TreeGiftReward(String id, String label) {
        this.id = id;
        this.label = label;
    }

    /** The reward a line of the hover is about; {@link #OTHER} for one this list does not know. */
    public static TreeGiftReward of(String hoverLine) {
        for (TreeGiftReward reward : values()) {
            if (reward != OTHER && hoverLine.startsWith(reward.label + " x")) {
                return reward;
            }
        }
        return OTHER;
    }
}
