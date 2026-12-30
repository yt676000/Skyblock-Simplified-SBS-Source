/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.recipe.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import sbs.modid.client.economy.recipe.model.ItemRef;
import sbs.modid.client.economy.recipe.model.SbsRecipe;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Turns the entries of a repo item's {@code recipes} array into Recipe Viewer recipes: the crafting
 * variants beyond the first, and three ways of getting an item that are not a crafting grid - a Kat
 * pet upgrade, the Trades menu and a mob's drop table. The array's forge and NPC shop entries are
 * shown by {@link ForgeRecipeProvider} and {@link NpcShopRecipes}, never from here.
 *
 * <p>Pure: no Minecraft, no files, no catalogue. Names and icons come in through {@link Refs}, and
 * whether {@code FROG;0} is a pet through a predicate, so the whole mapping is unit-tested against
 * archive-shaped JSON. Every field is read tolerantly ({@code count} is a number on one item and a
 * string on the next); an entry that does not have the parts its type needs is skipped, never
 * stored half-filled.
 *
 * <p><b>Categories.</b> The three non-crafting categories are {@link #EXTRA}. They are kept out of
 * {@link RecipeRegistry#recipesFor}, which the craft-cost resolver, the price estimator and the
 * craft helper read as "ways to craft this": a mob drop priced as a craft would make every drop
 * cost nothing. The viewer reads them through {@link RecipeRegistry#viewRecipesFor}.
 */
public final class RepoRecipeKinds {

    public static final String CRAFTING = "Crafting";
    public static final String KAT = "Kat Upgrade";
    public static final String TRADE = "Trade";
    public static final String MOB_DROP = "Mob Drop";

    /** The categories that are not a way to craft the item; display order in the viewer. */
    public static final List<String> EXTRA = List.of(KAT, TRADE, MOB_DROP);

    /** The pseudo-id coin costs use everywhere in the recipe code ({@code RecipeCostResolver}). */
    public static final String COINS = NpcShopRecipes.COINS;

    private static final String REPO_COIN = "SKYBLOCK_COIN";
    private static final String[] GRID_KEYS = {"A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3"};
    private static final String[] RARITIES = {"Common", "Uncommon", "Rare", "Epic", "Legendary", "Mythic"};
    private static final String SECTION_SIGN = String.valueOf((char) 0x00A7);

    private RepoRecipeKinds() {
    }

    /** Whether {@code category} is one of the non-crafting kinds ({@link #EXTRA}). */
    public static boolean isExtra(String category) {
        return category != null && EXTRA.contains(category);
    }

    /** Sort rank in the viewer: every crafting-like recipe first, then {@link #EXTRA} in its order. */
    public static int rank(String category) {
        int index = category == null ? -1 : EXTRA.indexOf(category);
        return index + 1;
    }

    /** Resolves a normalised id to a displayable reference (catalogue name and material). */
    @FunctionalInterface
    public interface Refs {
        ItemRef ref(String id, int count);
    }

    /**
     * Every recipe of one repo item's {@code recipes} array except the crafting entry the caller has
     * already stored from the same file.
     *
     * @param internalname  the item file's id (for a mob file, the mob's id)
     * @param displayname   the item file's display name, colour-coded
     * @param recipes       the {@code recipes} array, or {@code null}
     * @param firstCraftingStored whether the first crafting entry of the array was already stored
     *                      (the item has no top-level grid): it is then skipped here
     * @param topGrid       the item's top-level crafting grid, or {@code null}; an array crafting
     *                      entry with the same cells is the same recipe and is skipped
     * @param isPetKey      whether a {@code PET_<TYPE>} key is a known pet
     */
    public static List<SbsRecipe> convert(String internalname, String displayname, JsonArray recipes,
                                          boolean firstCraftingStored, Map<String, String> topGrid,
                                          Predicate<String> isPetKey, Refs refs) {
        List<SbsRecipe> out = new ArrayList<>();
        if (internalname == null || internalname.isBlank() || recipes == null) {
            return out;
        }
        boolean skipCrafting = firstCraftingStored;
        for (JsonElement element : recipes) {
            if (element == null || !element.isJsonObject()) {
                continue;
            }
            JsonObject entry = element.getAsJsonObject();
            String type = string(entry, "type");
            if (type == null) {
                continue;
            }
            switch (type.toLowerCase(Locale.ROOT)) {
                case "crafting" -> {
                    if (skipCrafting) {
                        skipCrafting = false;
                        continue;
                    }
                    add(out, crafting(internalname, entry, topGrid, isPetKey, refs));
                }
                case "katgrade" -> add(out, kat(entry, isPetKey, refs));
                case "trade" -> add(out, trade(internalname, entry, isPetKey, refs));
                case "drops" -> out.addAll(drops(internalname, displayname, entry, isPetKey, refs));
                default -> {
                    // "forge" and "npc_shop" belong to ForgeRecipeProvider and NpcShopRecipes;
                    // an unknown type is a newer archive shape: skipped, the rest of the item still loads
                }
            }
        }
        return out;
    }

    private static void add(List<SbsRecipe> out, SbsRecipe recipe) {
        if (recipe != null) {
            out.add(recipe);
        }
    }

    // ------------------------------------------------------------------ kinds

    private static SbsRecipe crafting(String internalname, JsonObject entry, Map<String, String> topGrid,
                                      Predicate<String> isPetKey, Refs refs) {
        String[] cells = new String[9];
        boolean same = topGrid != null;
        for (int i = 0; i < 9; i++) {
            cells[i] = blankToNull(string(entry, GRID_KEYS[i]));
            if (same && !java.util.Objects.equals(cells[i], blankToNull(topGrid.get(GRID_KEYS[i])))) {
                same = false;
            }
        }
        if (same) {
            return null; // the array repeats the top-level grid
        }
        String output = firstNonBlank(string(entry, "overrideOutputId"), internalname);
        ItemRef[] grid = new ItemRef[9];
        List<ItemRef> ingredients = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            ItemRef ref = stack(cells[i], isPetKey, refs);
            if (ref != null) {
                grid[i] = ref;
                merge(ingredients, ref);
            }
        }
        return finish(CRAFTING, SkyBlockRepoRecipeProvider.SOURCE_NAME,
                ref(output, amount(string(entry, "count")), isPetKey, refs), grid, ingredients);
    }

    private static SbsRecipe kat(JsonObject entry, Predicate<String> isPetKey, Refs refs) {
        String input = string(entry, "input");
        String output = string(entry, "output");
        if (input == null || output == null) {
            return null;
        }
        List<ItemRef> ingredients = new ArrayList<>();
        ItemRef from = ref(input, 1, isPetKey, refs);
        if (from != null) {
            ingredients.add(from);
        }
        ingredients.addAll(stacks(entry.get("items"), isPetKey, refs));
        long coins = (long) number(string(entry, "coins"), 0);
        if (coins > 0) {
            merge(ingredients, coins(coins));
        }
        long seconds = (long) number(string(entry, "time"), 0);
        String source = seconds > 0 ? "Kat, " + duration(seconds) : "Kat";
        return laidOut(KAT, source, ref(output, 1, isPetKey, refs), ingredients);
    }

    private static SbsRecipe trade(String internalname, JsonObject entry, Predicate<String> isPetKey, Refs refs) {
        String result = firstNonBlank(string(entry, "result"), internalname);
        return laidOut(TRADE, "Trades menu", stack(result, isPetKey, refs),
                stacks(entry.get("cost"), isPetKey, refs));
    }

    /**
     * One recipe per drop: the drop is the result and the mob its only "ingredient", so the drop's
     * page lists every mob that drops it and the mob's usages page lists its whole table.
     */
    private static List<SbsRecipe> drops(String internalname, String displayname, JsonObject entry,
                                         Predicate<String> isPetKey, Refs refs) {
        List<SbsRecipe> out = new ArrayList<>();
        JsonElement drops = entry.get("drops");
        if (drops == null || !drops.isJsonArray()) {
            return out;
        }
        String mobName = plain(firstNonBlank(string(entry, "name"), displayname));
        if (mobName.isEmpty()) {
            mobName = internalname;
        }
        for (JsonElement element : drops.getAsJsonArray()) {
            if (element == null || !element.isJsonObject()) {
                continue;
            }
            JsonObject drop = element.getAsJsonObject();
            ItemRef result = stack(string(drop, "id"), isPetKey, refs);
            if (result == null) {
                continue;
            }
            ItemRef mob = refs.ref(internalname.toUpperCase(Locale.ROOT), 1);
            if (mob == null) {
                continue;
            }
            mob.name = mobName;
            String chance = blankToNull(string(drop, "chance"));
            ItemRef[] grid = new ItemRef[9];
            grid[4] = mob;
            List<ItemRef> ingredients = new ArrayList<>();
            ingredients.add(mob);
            SbsRecipe recipe = finish(MOB_DROP, chance == null ? mobName : mobName + ", " + chance,
                    result, grid, ingredients);
            if (recipe != null) {
                out.add(recipe);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ building blocks

    private static SbsRecipe laidOut(String category, String source, ItemRef result, List<ItemRef> ingredients) {
        ItemRef[] grid = new ItemRef[9];
        for (int i = 0; i < ingredients.size() && i < 9; i++) {
            grid[i] = ingredients.get(i);
        }
        return finish(category, source, result, grid, ingredients);
    }

    private static SbsRecipe finish(String category, String source, ItemRef result, ItemRef[] grid,
                                    List<ItemRef> ingredients) {
        if (result == null || ingredients.isEmpty()) {
            return null;
        }
        SbsRecipe recipe = new SbsRecipe(category, source, result);
        recipe.grid = grid;
        recipe.ingredients = ingredients;
        return recipe;
    }

    /** {@code "ID:count"} strings in an array, or one such string. */
    private static List<ItemRef> stacks(JsonElement element, Predicate<String> isPetKey, Refs refs) {
        List<ItemRef> out = new ArrayList<>();
        if (element == null || element.isJsonNull()) {
            return out;
        }
        if (element.isJsonPrimitive()) {
            ItemRef ref = stack(element.getAsString(), isPetKey, refs);
            if (ref != null) {
                merge(out, ref);
            }
            return out;
        }
        if (element.isJsonArray()) {
            for (JsonElement part : element.getAsJsonArray()) {
                if (part != null && part.isJsonPrimitive()) {
                    ItemRef ref = stack(part.getAsString(), isPetKey, refs);
                    if (ref != null) {
                        merge(out, ref);
                    }
                }
            }
        }
        return out;
    }

    /** One {@code "ID:count"} string (count optional, sometimes fractional) as a reference. */
    static ItemRef stack(String raw, Predicate<String> isPetKey, Refs refs) {
        raw = blankToNull(raw);
        if (raw == null) {
            return null;
        }
        String id = raw;
        double count = 1;
        int colon = raw.lastIndexOf(':');
        if (colon > 0) {
            try {
                count = Double.parseDouble(raw.substring(colon + 1).trim());
                id = raw.substring(0, colon);
            } catch (NumberFormatException ignored) {
                // no numeric suffix: the whole string is the id
            }
        }
        if (REPO_COIN.equalsIgnoreCase(id.trim())) {
            return coins((long) Math.ceil(count));
        }
        return ref(id, amount(count), isPetKey, refs);
    }

    /**
     * A reference for an archive id, under the id the viewer opens that item with (see
     * {@link #normalizeId}); a pet's rarity goes into its name.
     */
    static ItemRef ref(String rawId, int count, Predicate<String> isPetKey, Refs refs) {
        if (rawId == null || rawId.isBlank()) {
            return null;
        }
        String upper = rawId.trim().toUpperCase(Locale.ROOT);
        int semi = upper.indexOf(';');
        String suffix = semi > 0 ? upper.substring(semi + 1) : "";
        String id = normalizeId(upper, isPetKey);
        ItemRef ref = refs.ref(id, count);
        if (ref == null) {
            return null;
        }
        if (id.startsWith("PET_") && semi > 0 && !suffix.isEmpty() && suffix.chars().allMatch(Character::isDigit)) {
            int rarity = Integer.parseInt(suffix);
            if (rarity >= 0 && rarity < RARITIES.length) {
                // One catalogue key per pet; the rarity lives only in the label (Kat upgrades differ by it).
                ref.name = RARITIES[rarity] + " " + ref.name;
            }
        }
        return ref;
    }

    /**
     * The archive's {@code <TYPE>;<n>} ids in the catalogue's spelling: a pet at a rarity becomes
     * {@code PET_<TYPE>}, an enchanted book {@code ENCHANTMENT_<NAME>_<LEVEL>} (the Bazaar product id);
     * attribute shards, potions and anything else keep the archive id.
     */
    static String normalizeId(String upperId, Predicate<String> isPetKey) {
        int semi = upperId.indexOf(';');
        if (semi <= 0 || semi == upperId.length() - 1) {
            return upperId;
        }
        String type = upperId.substring(0, semi);
        String suffix = upperId.substring(semi + 1);
        if (!suffix.chars().allMatch(Character::isDigit)) {
            return upperId;
        }
        if (isPetKey.test("PET_" + type)) {
            return "PET_" + type;
        }
        if (type.startsWith("ATTRIBUTE_SHARD") || type.startsWith("POTION_")) {
            return upperId;
        }
        return "ENCHANTMENT_" + type + "_" + suffix;
    }

    static ItemRef coins(long amount) {
        return new ItemRef(COINS, "gold_nugget", "Coins", (int) Math.min(Integer.MAX_VALUE, Math.max(1, amount)));
    }

    private static void merge(List<ItemRef> ingredients, ItemRef ref) {
        for (ItemRef existing : ingredients) {
            if (existing.lookupId().equals(ref.lookupId())) {
                existing.count += ref.count;
                return;
            }
        }
        ingredients.add(ref);
    }

    /** "21600" seconds as "6h", "90" as "1m 30s", "86400" as "1d". */
    static String duration(long seconds) {
        long days = seconds / 86_400;
        long hours = seconds % 86_400 / 3_600;
        long minutes = seconds % 3_600 / 60;
        long secs = seconds % 60;
        StringBuilder sb = new StringBuilder();
        append(sb, days, "d");
        append(sb, hours, "h");
        append(sb, minutes, "m");
        append(sb, secs, "s");
        return sb.isEmpty() ? "0s" : sb.toString();
    }

    private static void append(StringBuilder sb, long value, String unit) {
        if (value > 0) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(value).append(unit);
        }
    }

    private static int amount(String raw) {
        return amount(number(raw, 1));
    }

    private static int amount(double value) {
        return (int) Math.max(1, Math.min(Integer.MAX_VALUE, Math.ceil(value)));
    }

    private static double number(String raw, double fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** A primitive member as text (numbers included), or {@code null}. */
    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String firstNonBlank(String first, String second) {
        String a = blankToNull(first);
        return a != null ? a : blankToNull(second);
    }

    /** Colour codes stripped, trimmed; one-time conversion path, so the regex is fine here. */
    private static String plain(String text) {
        return text == null ? "" : text.replaceAll(SECTION_SIGN + ".", "").trim();
    }
}
