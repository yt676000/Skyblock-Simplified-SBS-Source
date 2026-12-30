/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.model;

import sbs.modid.client.core.data.VersionedDocument;
import sbs.modid.client.core.item.Rarity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The bundled list of what each reward chest can hold, per floor. */
public final class RewardChestPools implements VersionedDocument {

    public int schemaVersion;
    public int dataVersion;
    /** Item id to rarity name, for every id used in {@link #floors}. */
    public Map<String, String> rarities = new LinkedHashMap<>();
    /** Floor ({@code F1}-{@code F7}, {@code M1}-{@code M7}) to chest tier ({@code WOOD}...) to item ids. */
    public Map<String, Map<String, List<String>>> floors = new LinkedHashMap<>();

    /**
     * How often each item of {@link #floors}, in the same order, is a near miss, in tenths of a percent. From
     * the known drop weights, with a Recombobulator 3000 as 25%; not a drop chance.
     */
    public Map<String, Map<String, List<Integer>>> nearMiss = new LinkedHashMap<>();

    @Override
    public int schemaVersion() {
        return schemaVersion;
    }

    @Override
    public int dataVersion() {
        return dataVersion;
    }

    @Override
    public boolean valid() {
        return floors != null && !floors.isEmpty() && rarities != null;
    }

    /** The items of one chest, empty when the floor has no such chest or is unknown. */
    public List<CaseItem> pool(String floor, String tier) {
        Map<String, List<String>> chests = floors.get(floor);
        List<String> ids = chests == null ? null : chests.get(tier);
        if (ids == null) {
            return List.of();
        }
        List<CaseItem> out = new ArrayList<>(ids.size());
        for (String id : ids) {
            out.add(new CaseItem(id, rarity(rarities.get(id))));
        }
        return List.copyOf(out);
    }

    /** The chance of a near miss with this item, 0 to 1; 0 when unknown. */
    public double nearMissChance(String floor, String tier, String id) {
        List<String> ids = floors.getOrDefault(floor, Map.of()).getOrDefault(tier, List.of());
        List<Integer> chances = nearMiss.getOrDefault(floor, Map.of()).getOrDefault(tier, List.of());
        int at = ids.indexOf(id);
        return at < 0 || at >= chances.size() ? 0 : chances.get(at) / 1000.0;
    }

    private static Rarity rarity(String name) {
        for (Rarity rarity : Rarity.values()) {
            if (rarity.name().equals(name)) {
                return rarity;
            }
        }
        return Rarity.COMMON;
    }
}
