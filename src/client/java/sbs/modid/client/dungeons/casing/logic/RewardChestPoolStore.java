/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.logic;

import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.core.data.VersionedDataStore;
import sbs.modid.client.dungeons.casing.model.CaseItem;
import sbs.modid.client.dungeons.casing.model.RewardChestPools;

import java.util.List;

/**
 * The items a reward chest can hold on a floor, used as filler on the case-opening reel (bundled
 * data only). A pool never encodes drop rates and never decides a reward: the server has filled the
 * chest before the animation starts.
 *
 * <p>Certainty: {@code WIKI}. The upper part of the Bedrock lists and all of M7 Bedrock are only
 * known per floor, not per chest; docs/features/dungeon-case-opening.md lists the gaps.
 */
public final class RewardChestPoolStore {

    private static final int SUPPORTED_SCHEMA = 1;

    private static final VersionedDataStore<RewardChestPools> STORE = new VersionedDataStore<>(
            "RewardChestPools",
            "/assets/" + SkyblockSimplifiedSBS.MOD_ID + "/dungeons/reward-chests.json",
            SBSFiles.root().resolve("data").resolve("reward-chests.json"),
            null, RewardChestPools.class, SUPPORTED_SCHEMA);

    private RewardChestPoolStore() {
    }

    public static void load() {
        STORE.load();
    }

    /** The chance of a near miss with this item, 0 to 1. */
    public static double nearMissChance(String floor, String tier, String id) {
        RewardChestPools data = STORE.get();
        return data == null ? 0 : data.nearMissChance(floor, tier, id);
    }

    /**
     * The pool of one chest.
     *
     * @param floor {@code F1}-{@code F7} or {@code M1}-{@code M7}
     * @param tier  {@code WOOD} ... {@code BEDROCK}
     * @return the items, empty when the floor has no such chest or is unknown
     */
    public static List<CaseItem> pool(String floor, String tier) {
        RewardChestPools data = STORE.get();
        return data == null ? List.of() : data.pool(floor, tier);
    }
}
