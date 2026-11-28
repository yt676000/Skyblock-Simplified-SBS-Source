/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.recipe.logic;

import sbs.modid.client.economy.npcshop.logic.NpcShopCatalog;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What one unit of an item costs from an NPC shop, in coins: the cheaper of the recipe repo's
 * {@code npc_shop} offers and the coins-only offers this client has seen in a shop menu
 * ({@link NpcShopCatalog}). {@code null} when no NPC sells it for coins alone.
 */
public final class NpcBuyPrices {

    private static final NpcBuyPrices INSTANCE = new NpcBuyPrices();

    private volatile Map<String, Long> learned = Map.of();
    private volatile int learnedGeneration = -1;

    private NpcBuyPrices() {
    }

    public static NpcBuyPrices getInstance() {
        return INSTANCE;
    }

    public Long unitPrice(String lookupId) {
        if (lookupId == null || lookupId.isEmpty()) {
            return null;
        }
        String id = lookupId.toUpperCase(Locale.ROOT);
        Long repo = SkyBlockRepoRecipeProvider.getInstance().npcShopPrice(id);
        Long seen = learned().get(id);
        if (repo == null) {
            return seen;
        }
        return seen == null ? repo : Math.min(repo, seen);
    }

    /** The learned catalog folded to id → cheapest unit price, rebuilt only when it changed. */
    private Map<String, Long> learned() {
        NpcShopCatalog catalog = NpcShopCatalog.getInstance();
        int generation = catalog.generation();
        if (generation != learnedGeneration) {
            Map<String, Long> map = new HashMap<>();
            for (NpcShopCatalog.Entry e : catalog.all()) {
                if (e.itemId != null && e.cost().coinsOnly() && e.coins > 0) {
                    long unit = Math.max(1L, Math.round((double) e.coins / Math.max(1, e.stackSize)));
                    map.merge(e.itemId.toUpperCase(Locale.ROOT), unit, Math::min);
                }
            }
            learned = Map.copyOf(map);
            learnedGeneration = generation;
        }
        return learned;
    }
}
