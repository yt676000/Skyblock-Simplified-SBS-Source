/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.social.chat.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The kinds of reward of a Crystal Hollows treasure chest a player can have written out in the compact
 * line. The id is the config value and must never change.
 */
public enum ChestReward {
    POWDER("powder", "Powder", " Powder"),
    GEMSTONES("gemstones", "Gemstones", " Gemstone"),
    ESSENCE("essence", "Essence", " Essence"),
    /** Every reward that is none of the above, a rare one among them. */
    OTHER("other", "Everything Else", null);

    private static final Pattern AMOUNT = Pattern.compile(" x[\\d.,]+[kKmMbB]?$");

    public final String id;
    public final String label;
    private final String ending;

    ChestReward(String id, String label, String ending) {
        this.id = id;
        this.label = label;
        this.ending = ending;
    }

    /** The kind of a reward line such as "Gemstone Powder x1,361"; {@link #OTHER} for one not known. */
    public static ChestReward of(String line) {
        Matcher amount = AMOUNT.matcher(line);
        String name = amount.replaceFirst("");
        for (ChestReward reward : values()) {
            if (reward.ending != null && name.endsWith(reward.ending)) {
                return reward;
            }
        }
        return OTHER;
    }
}
