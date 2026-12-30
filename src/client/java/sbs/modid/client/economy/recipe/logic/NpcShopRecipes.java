/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.recipe.logic;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.economy.forge.ui.ForgeFormat;
import sbs.modid.client.economy.npcshop.logic.NpcShopCatalog;
import sbs.modid.client.economy.npcshop.model.ShopCost;
import sbs.modid.client.economy.recipe.model.ItemRef;
import sbs.modid.client.economy.recipe.model.SbsRecipe;
import sbs.modid.client.helper.npc.SkyblockNpcs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What an NPC sells, shown as a recipe: the price in the grid, the item as the result, the NPC as the
 * source. From the shops the player has opened ({@link NpcShopCatalog}) and the item database's shop
 * entries; for an offer known to both, what the player's own menu showed wins.
 *
 * <p><b>For looking at only</b>, through {@link RecipeRegistry#viewRecipesFor}. These are kept out of
 * {@link RecipeRegistry#recipesFor}: that list decides Craft Helper trees and craft costs, where a
 * shop offer would push real crafting recipes aside.
 */
public final class NpcShopRecipes {

    public static final String CATEGORY = "NPC";
    /** The id the rest of the mod uses for coins as an ingredient; see {@link RecipeCostResolver}. */
    public static final String COINS = "COINS";

    /** One thing asked for, by id. */
    public record Cost(String id, long amount) {
    }

    /** One shop offer of the item database. */
    public record Offer(String npc, String itemId, int count, List<Cost> costs) {
        boolean usable() {
            return npc != null && !npc.isBlank() && itemId != null && !itemId.isBlank()
                    && costs != null && !costs.isEmpty();
        }
    }

    private static Map<String, List<SbsRecipe>> index = Map.of();
    private static Map<String, List<SbsRecipe>> costIndex = Map.of();
    private static int builtLearned = -1;
    private static List<Offer> builtRepo;
    private static int builtCatalog = -1;

    private NpcShopRecipes() {
    }

    /** The shop offers for an item, or an empty list. The index is rebuilt only when a source changed. */
    static synchronized List<SbsRecipe> forItem(String lookupId) {
        rebuildIfChanged();
        return index.getOrDefault(SkyBlockItemCatalog.canonicalId(lookupId), List.of());
    }

    /** The shop offers that take an item (or coins, bits, ...) as payment, or an empty list. */
    static synchronized List<SbsRecipe> paidWith(String lookupId) {
        rebuildIfChanged();
        return costIndex.getOrDefault(SkyBlockItemCatalog.canonicalId(lookupId), List.of());
    }

    private static void rebuildIfChanged() {
        int learned = NpcShopCatalog.getInstance().generation();
        List<Offer> repo = SkyBlockRepoRecipeProvider.getInstance().npcShopOffers();
        int catalog = SkyBlockItemCatalog.getInstance().all().size();   // names arrive after startup
        if (learned != builtLearned || repo != builtRepo || catalog != builtCatalog) {
            index = build(NpcShopCatalog.getInstance().all(), repo);
            costIndex = byCost(index);
            builtLearned = learned;
            builtRepo = repo;
            builtCatalog = catalog;
        }
    }

    /** The offers of {@code byResult} by what they cost, sorted by NPC and item for a steady order. */
    static Map<String, List<SbsRecipe>> byCost(Map<String, List<SbsRecipe>> byResult) {
        Map<String, List<SbsRecipe>> out = new HashMap<>();
        for (List<SbsRecipe> offers : byResult.values()) {
            for (SbsRecipe offer : offers) {
                Set<String> paid = new HashSet<>();
                for (ItemRef cost : offer.ingredients) {
                    String id = SkyBlockItemCatalog.canonicalId(cost.lookupId());
                    if (paid.add(id)) {
                        out.computeIfAbsent(id, k -> new ArrayList<>()).add(offer);
                    }
                }
            }
        }
        Comparator<SbsRecipe> order = Comparator.<SbsRecipe, String>comparing(offer -> offer.source)
                .thenComparing(offer -> offer.result.lookupId()).thenComparingInt(offer -> offer.result.count);
        out.values().forEach(offers -> offers.sort(order));
        return out;
    }

    /** Whether a recipe is an NPC's shop offer; its {@code source} is then the NPC's name. */
    public static boolean isShop(SbsRecipe recipe) {
        return recipe != null && CATEGORY.equals(recipe.category) && recipe.source != null
                && !recipe.source.isBlank();
    }

    /** Where the selling NPC stands, in the longest wording that {@code fits}; else the shortest. */
    public static String place(SbsRecipe recipe, Predicate<String> fits) {
        List<String> texts = SkyblockNpcs.placeTexts(recipe.source);
        if (texts.isEmpty()) {
            return "Location not known yet";
        }
        return texts.stream().filter(fits).findFirst().orElse(texts.getLast());
    }

    /** Whether a click can lead to the NPC: its coordinates are known and the locator is on. */
    public static boolean canLocate(SbsRecipe recipe) {
        return isShop(recipe) && ConfigManager.getInstance().get().recipeViewer.npcLocator
                && SkyblockNpcs.find(recipe.source) != null;
    }

    static Map<String, List<SbsRecipe>> build(List<NpcShopCatalog.Entry> learned, List<Offer> repo) {
        Map<String, List<SbsRecipe>> out = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (NpcShopCatalog.Entry entry : learned) {
            List<ItemRef> costs = new ArrayList<>();
            if (entry.coins != null && entry.coins > 0) {
                costs.add(ref(COINS, entry.coins));
            }
            if (entry.bits != null && entry.bits > 0) {
                costs.add(ref("SKYBLOCK_BIT", entry.bits));
            }
            for (ShopCost.ItemCost item : entry.items) {
                costs.add(byName(item.name(), item.amount()));
            }
            ItemRef result = ref(entry.itemId, Math.max(1, entry.stackSize));
            if (SkyBlockItemCatalog.getInstance().byId(entry.itemId) == null && entry.name != null) {
                result.name = entry.name;
            }
            // The menu's own offer: hides the database's one of the same size.
            add(out, seen, entry.npc, result, costs, "");
        }
        for (Offer offer : repo) {
            if (offer != null && offer.usable()) {
                List<ItemRef> costs = offer.costs().stream().map(cost -> ref(cost.id(), cost.amount())).toList();
                add(out, seen, offer.npc(), ref(offer.itemId(), Math.max(1, offer.count())), costs,
                        costs.stream().map(cost -> cost.lookupId() + ":" + cost.count).toList().toString());
            }
        }
        return out;
    }

    /** {@code price} tells database offers of one NPC and item apart; empty for one seen in game. */
    private static void add(Map<String, List<SbsRecipe>> out, Set<String> seen, String npc, ItemRef result,
                            List<ItemRef> costs, String price) {
        String id = SkyBlockItemCatalog.canonicalId(result.lookupId());
        String offered = npc.toLowerCase(Locale.ROOT) + "|" + id + "|" + result.count + "|";
        if (costs.isEmpty() || seen.contains(offered) || !seen.add(offered + price)) {
            return;
        }
        SbsRecipe recipe = new SbsRecipe(CATEGORY, npc, result);
        recipe.grid = new ItemRef[9];
        for (int i = 0; i < costs.size(); i++) {
            if (i < 9) {
                recipe.grid[i] = costs.get(i);
            }
            recipe.ingredients.add(costs.get(i));
        }
        out.computeIfAbsent(id, k -> new ArrayList<>()).add(recipe);
    }

    private static ItemRef byName(String name, int amount) {
        SkyBlockItemCatalog.Entry entry = SkyBlockItemCatalog.getInstance().byName(name);
        // Unknown name: an id made from it resolves to nothing, so the row shows no invented price.
        return entry != null ? new ItemRef(entry.id, entry.material, entry.name, amount)
                : new ItemRef(name.toUpperCase(Locale.ROOT).replace(' ', '_'), "paper", name, amount);
    }

    private static ItemRef ref(String id, long amount) {
        // Archive ids of pets and enchanted books (SHARPNESS;1) become the ids their pages open with.
        return RepoRecipeKinds.ref(id, (int) Math.min(Integer.MAX_VALUE, Math.max(1, amount)),
                SkyBlockRepoRecipeProvider::isPetKey, NpcShopRecipes::catalogueRef);
    }

    private static ItemRef catalogueRef(String id, int count) {
        if (COINS.equals(id) || "SKYBLOCK_COIN".equals(id)) {
            return new ItemRef(COINS, "gold_nugget", "Coins", count);
        }
        SkyBlockItemCatalog.Entry entry = SkyBlockItemCatalog.getInstance().byId(id);
        if (entry != null) {
            return new ItemRef(id, entry.material, entry.name, count);
        }
        // Other currencies (SKYBLOCK_BIT, SKYBLOCK_PELT, ...) are no items, so the catalogue has none.
        boolean currency = id.startsWith("SKYBLOCK_");
        return new ItemRef(id, currency ? "gold_nugget" : "paper",
                ForgeFormat.displayName(currency ? id.substring("SKYBLOCK_".length()) : id), count);
    }
}
