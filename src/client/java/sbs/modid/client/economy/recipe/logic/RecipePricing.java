/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.recipe.logic;

import sbs.modid.client.economy.prices.BazaarPriceCache;
import sbs.modid.client.economy.recipe.model.ItemRef;
import sbs.modid.client.economy.recipe.model.SbsRecipe;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The price table under a recipe in the Recipe Viewer: every ingredient and the result, each at the
 * Bazaar insta-buy price and at the buy-order price, plus the total for one craft.
 *
 * <p>Every row is priced at the <b>cheapest way to get it</b>, per column: the market price (Bazaar,
 * else lowest BIN via {@link PriceEstimator#buyPrice}), the NPC shop price ({@link NpcBuyPrices}),
 * or crafting it from its own recipe ({@link RecipeCostResolver#craftCost}: the same rule applied
 * recursively, cycle-guarded and depth-capped). {@link Line#source} says which one won so the row can
 * show it. A row is {@code ?} only when none of the three is known.
 *
 * <p>The buy-order figure is the product's instant-sell price - the top buy order on the book, which
 * is what a new order has to beat. An item that is not on the Bazaar has one market price and shows
 * it in both columns. The craft cost is built from insta-buy leaves, so in the buy-order column it is
 * an upper bound.
 */
public final class RecipePricing {

    /** Where a row's price came from; {@link #tag} is the short marker the viewer draws. */
    public enum Source {
        BAZAAR("BZ", "Bazaar"),
        AUCTION("AH", "Auction House lowest BIN"),
        NPC("NPC", "NPC shop"),
        CRAFT("Craft", "crafted from its own recipe");

        public final String tag;
        public final String description;

        Source(String tag, String description) {
            this.tag = tag;
            this.description = description;
        }
    }

    /** One market unit price pair; either side {@code null} when unknown. */
    public record Unit(Long insta, Long order, boolean bazaar) {
        static final Unit NONE = new Unit(null, null, false);
    }

    /**
     * One row: an item, how many, and both totals for that many ({@code null} when unpriced).
     *
     * @param source      where the insta-buy figure came from, {@code null} when unpriced or for coins
     * @param orderSource where the buy-order figure came from, {@code null} when unpriced
     */
    public record Line(ItemRef item, int count, Long insta, Long order, boolean bazaar, Source source,
                       Source orderSource) {
    }

    /**
     * The whole table.
     *
     * @param complete false when at least one ingredient has no price, so the totals are a floor
     */
    public record Table(Line result, List<Line> ingredients, long totalInsta, long totalOrder,
                        boolean complete) {
    }

    private static final long CACHE_TTL_MS = 2_000L;
    private static final Map<SbsRecipe, CachedTable> CACHE = new IdentityHashMap<>();

    private RecipePricing() {
    }

    /**
     * The table for a recipe against the live caches. Drawn every frame, so a table is reused for a
     * short while: a cold craft-cost tree walks many recipes.
     */
    public static Table of(SbsRecipe recipe) {
        long now = System.currentTimeMillis();
        synchronized (CACHE) {
            CachedTable cached = CACHE.get(recipe);
            if (cached != null && now - cached.at() < CACHE_TTL_MS) {
                return cached.table();
            }
        }
        RecipeCostResolver resolver = RecipeCostResolver.getInstance();
        Table table = of(recipe, RecipePricing::livePrice, resolver::craftCost,
                id -> NpcBuyPrices.getInstance().unitPrice(id));
        synchronized (CACHE) {
            if (CACHE.size() > 64) {
                CACHE.clear();
            }
            CACHE.put(recipe, new CachedTable(table, now));
        }
        return table;
    }

    /** Market prices only - no craft or NPC option. */
    public static Table of(SbsRecipe recipe, Function<String, Unit> prices) {
        return of(recipe, prices, id -> null, id -> null);
    }

    /**
     * The table against any sources (tests pass maps).
     *
     * @param market per-unit market prices
     * @param craft  per-unit cost to craft the item from its own recipe, or {@code null}
     * @param npc    per-unit NPC shop price, or {@code null}
     */
    public static Table of(SbsRecipe recipe, Function<String, Unit> market, Function<String, Long> craft,
                           Function<String, Long> npc) {
        List<Line> lines = new ArrayList<>();
        long insta = 0;
        long order = 0;
        boolean complete = true;
        for (ItemRef ing : recipe.ingredients) {
            Line line = line(ing, market, craft, npc);
            lines.add(line);
            if (line.insta() == null || line.order() == null) {
                complete = false;
            } else {
                insta += line.insta();
                order += line.order();
            }
        }
        Line result = recipe.result == null ? null : line(recipe.result, market, craft, npc);
        return new Table(result, List.copyOf(lines), insta, order, complete);
    }

    private static Line line(ItemRef item, Function<String, Unit> market, Function<String, Long> craft,
                             Function<String, Long> npc) {
        int count = Math.max(1, item.count);
        String id = item.lookupId();
        if (NpcShopRecipes.COINS.equals(id)) {
            return new Line(item, count, (long) count, (long) count, false, null, null);   // its own price
        }
        Unit unit = market.apply(id);
        if (unit == null) {
            unit = Unit.NONE;
        }
        Source marketSource = unit.bazaar() ? Source.BAZAAR : Source.AUCTION;
        Long npcUnit = npc.apply(id);
        Long craftUnit = craft.apply(id);
        Pick insta = cheapest(unit.insta(), marketSource, npcUnit, craftUnit);
        Pick order = cheapest(unit.order(), marketSource, npcUnit, craftUnit);
        return new Line(item, count, times(insta.price(), count), times(order.price(), count), unit.bazaar(),
                insta.source(), order.source());
    }

    /** Lowest known price; ties go to the market, then the NPC, then crafting. */
    static Pick cheapest(Long market, Source marketSource, Long npc, Long craft) {
        Pick best = new Pick(null, null);
        best = better(best, market, marketSource);
        best = better(best, npc, Source.NPC);
        return better(best, craft, Source.CRAFT);
    }

    private static Pick better(Pick current, Long price, Source source) {
        if (price == null || price <= 0) {
            return current;
        }
        return current.price() == null || price < current.price() ? new Pick(price, source) : current;
    }

    /** A chosen unit price and where it came from. */
    record Pick(Long price, Source source) {
    }

    private record CachedTable(Table table, long at) {
    }

    private static Long times(Long unit, int count) {
        return unit == null ? null : unit * count;
    }

    /** Bazaar first (insta-buy / top buy order), else the single lowest-BIN-style price. */
    public static Unit livePrice(String lookupId) {
        if (lookupId == null || lookupId.isEmpty()) {
            return Unit.NONE;
        }
        String id = lookupId.toUpperCase(Locale.ROOT);
        BazaarPriceCache.BzPrice bz = BazaarPriceCache.getInstance().get(id);
        if (bz != null && (bz.buy() > 0 || bz.sell() > 0)) {
            return new Unit(bz.buy() > 0 ? bz.buy() : null, bz.sell() > 0 ? bz.sell() : null, true);
        }
        Long single = PriceEstimator.getInstance().buyPrice(id);
        return single == null ? Unit.NONE : new Unit(single, single, false);
    }
}
