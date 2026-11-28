/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.recipe.logic;

import sbs.modid.client.economy.recipe.model.ItemRef;
import sbs.modid.client.economy.recipe.model.SbsRecipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Recursive acquisition cost: what obtaining one unit of an item cheapest-path costs right now,
 * where every node is {@code min(market buy price, NPC shop price, cheapest recipe priced by this
 * same rule)}.
 *
 * <p>{@link PriceEstimator} deliberately stays one level deep for its tooltip comparison; this
 * resolver exists for the callers that need the whole tree - a minion craft priced down to raw
 * materials, where an ingredient like Enchanted Snow Block is itself never bought directly.
 *
 * <p><b>Guards.</b> A per-call visiting set breaks recipe cycles (scraped data does contain them:
 * A crafts from B, B un-crafts from A), and a depth cap bounds pathological chains. Results are
 * memoized with a short TTL since every leaf is a live market price. {@code COINS} is the pseudo-id
 * NPC trade costs use and is worth exactly 1 by definition.
 *
 * <p>Thread-safe; called from background threads only (leaf lookups are lock-free cache reads,
 * but a cold tree walks many recipes).
 */
public final class RecipeCostResolver {

    private static final RecipeCostResolver INSTANCE = new RecipeCostResolver(
            id -> PriceEstimator.getInstance().buyPrice(id),
            id -> RecipeRegistry.getInstance().recipesFor(id),
            id -> NpcBuyPrices.getInstance().unitPrice(id));

    private static final long CACHE_TTL_MS = 30_000L;
    private static final int MAX_DEPTH = 8;

    private final Function<String, Long> buyPrice;
    private final Function<String, List<SbsRecipe>> recipes;
    private final Function<String, Long> npcPrice;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    /** Injectable for tests; production goes through {@link #getInstance()}. */
    RecipeCostResolver(Function<String, Long> buyPrice, Function<String, List<SbsRecipe>> recipes) {
        this(buyPrice, recipes, id -> null);
    }

    /**
     * @param npcPrice coins for one unit from an NPC shop, or {@code null}; a leaf option next to the
     *                 market price, so an NPC-sold ingredient deep in a tree is never left unpriced
     */
    RecipeCostResolver(Function<String, Long> buyPrice, Function<String, List<SbsRecipe>> recipes,
                       Function<String, Long> npcPrice) {
        this.buyPrice = buyPrice;
        this.recipes = recipes;
        this.npcPrice = npcPrice;
    }

    /**
     * Cheapest cost of one unit of {@code lookupId} made from its own recipes (every ingredient by
     * {@link #cost}'s rule), ignoring buying the item itself; {@code null} when no recipe is fully
     * priceable. The Recipe Viewer compares this against the market and NPC price per row.
     */
    public Long craftCost(String lookupId) {
        if (lookupId == null || lookupId.isEmpty()) {
            return null;
        }
        String id = lookupId.toUpperCase(Locale.ROOT);
        Set<String> visiting = new HashSet<>();
        visiting.add(id);
        return cheapestRecipe(id, visiting, 0);
    }

    /** Market price or NPC price, whichever is lower; {@code null} when neither is known. */
    private Long direct(String id) {
        return min(buyPrice.apply(id), npcPrice.apply(id));
    }

    static Long min(Long a, Long b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : Math.min(a, b);
    }

    public static RecipeCostResolver getInstance() {
        return INSTANCE;
    }

    /**
     * Cheapest acquisition cost per unit of {@code lookupId}, or {@code null} when neither a
     * market price nor a fully priceable recipe exists (unknown, never guessed).
     */
    public Long cost(String lookupId) {
        if (lookupId == null || lookupId.isEmpty()) {
            return null;
        }
        return resolve(lookupId.toUpperCase(Locale.ROOT), new HashSet<>(), 0);
    }

    private Long resolve(String id, Set<String> visiting, int depth) {
        if ("COINS".equals(id)) {
            return 1L;
        }
        CacheEntry cached = cache.get(id);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.computedAt < CACHE_TTL_MS) {
            return cached.cost;
        }
        if (depth > MAX_DEPTH || !visiting.add(id)) {
            // Cycle or runaway chain: fall back to the direct price alone, and do NOT cache -
            // this partial answer depends on the path that led here.
            return direct(id);
        }
        try {
            Long best = min(direct(id), cheapestRecipe(id, visiting, depth));
            cache.put(id, new CacheEntry(best, now));
            return best;
        } finally {
            visiting.remove(id);
        }
    }

    /**
     * What one unit made by this particular recipe costs, every ingredient priced by {@link #cost}'s
     * rule; {@code null} when an ingredient cannot be priced. The Craft Helper orders an item's
     * recipes by this, cheapest first.
     */
    public Long unitCost(SbsRecipe recipe) {
        if (recipe == null || recipe.result == null) {
            return null;
        }
        Set<String> visiting = new HashSet<>();
        visiting.add(recipe.result.lookupId().toUpperCase(Locale.ROOT));
        return perUnit(recipe, visiting, 0);
    }

    /** The cheapest fully-priceable recipe for {@code id} per unit produced, or {@code null}. */
    private Long cheapestRecipe(String id, Set<String> visiting, int depth) {
        List<SbsRecipe> candidates = new ArrayList<>(recipes.apply(id));
        candidates.sort(Comparator.comparingInt(RecipeCostResolver::sourceRank));
        Long best = null;
        for (SbsRecipe recipe : candidates) {
            Long perUnit = perUnit(recipe, visiting, depth);
            if (perUnit != null && (best == null || perUnit < best)) {
                best = perUnit;
            }
        }
        return best;
    }

    /** One recipe's cost per unit produced, or {@code null} when it is not fully priceable. */
    private Long perUnit(SbsRecipe recipe, Set<String> visiting, int depth) {
        long total = 0;
        if (recipe.ingredients.isEmpty()) {
            return null;
        }
        for (ItemRef ingredient : recipe.ingredients) {
            Long unit = resolve(ingredient.lookupId().toUpperCase(Locale.ROOT), visiting, depth + 1);
            if (unit == null) {
                return null;
            }
            total += unit * Math.max(1, ingredient.count);
        }
        if (total <= 0) {
            return null;
        }
        int produced = recipe.result == null ? 1 : Math.max(1, recipe.result.count);
        return Math.round((double) total / produced);
    }

    /** Same source preference as {@link PriceEstimator}: scraped menus, then database, vanilla last. */
    private static int sourceRank(SbsRecipe recipe) {
        if ("vanilla".equalsIgnoreCase(recipe.category)) {
            return 2;
        }
        return SkyBlockRepoRecipeProvider.SOURCE_NAME.equals(recipe.source) ? 1 : 0;
    }

    private record CacheEntry(Long cost, long computedAt) {
    }
}
