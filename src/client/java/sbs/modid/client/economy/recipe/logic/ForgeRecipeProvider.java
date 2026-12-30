/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.recipe.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import sbs.modid.client.economy.forge.ui.ForgeFormat;
import sbs.modid.client.economy.recipe.model.ForgeRecipe;
import sbs.modid.client.economy.recipe.model.ItemRef;
import sbs.modid.client.economy.recipe.model.SbsRecipe;

/**
 * Dwarven Forge recipes in the Recipe Viewer, so the player no longer opens the wiki to see what a
 * forge item needs. No download of its own: it converts the {@link ForgeRecipe}s the repo provider
 * already parses for the forge-flip ranking into {@link SbsRecipe}s of category {@code "Forge"}.
 *
 * <p>The inputs fill the 3x3 grid in order (a forge recipe has at most six), so the existing grid,
 * price table and click-through work unchanged. The source carries the forge time and the unlock
 * note, which the viewer shows beside the result and in "Obtain via".
 */
public final class ForgeRecipeProvider implements RecipeProvider {

    private static final ForgeRecipeProvider INSTANCE = new ForgeRecipeProvider();

    private ForgeRecipeProvider() {
    }

    public static ForgeRecipeProvider getInstance() {
        return INSTANCE;
    }

    @Override
    public String name() {
        return "Forge";
    }

    @Override
    public List<SbsRecipe> loadRecipes() {
        Map<String, ForgeRecipe> forge = SkyBlockRepoRecipeProvider.getInstance().forgeRecipes();
        List<SbsRecipe> out = new ArrayList<>(forge.size());
        for (ForgeRecipe recipe : forge.values()) {
            SbsRecipe converted = convert(recipe);
            if (converted != null) {
                out.add(converted);
            }
        }
        return out;
    }

    static SbsRecipe convert(ForgeRecipe recipe) {
        if (recipe == null || !recipe.usable()) {
            return null;
        }
        String source = ForgeFormat.duration(recipe.durationSeconds);
        if (recipe.requirement != null && !recipe.requirement.isBlank()) {
            source += " · " + recipe.requirement;
        }
        SbsRecipe out = new SbsRecipe("Forge", source,
                ref(recipe.outputId, recipe.label(), recipe.outputCount));
        out.grid = new ItemRef[9];
        int cell = 0;
        for (ForgeRecipe.Ingredient input : recipe.inputs) {
            ItemRef ref = ref(input.itemId, null, input.count);
            if (cell < 9) {
                out.grid[cell++] = ref;
            }
            out.ingredients.add(new ItemRef(ref.skyblockId, ref.material, ref.name, ref.count));
        }
        return out;
    }

    private static ItemRef ref(String id, String fallbackName, double count) {
        // The archive files a forged pet as AMMONITE;4, its page opens as PET_AMMONITE.
        return RepoRecipeKinds.ref(id, (int) Math.ceil(count), SkyBlockRepoRecipeProvider::isPetKey,
                (viewId, amount) -> catalogueRef(viewId, fallbackName, amount));
    }

    private static ItemRef catalogueRef(String id, String fallbackName, int count) {
        SkyBlockItemCatalog.Entry entry = SkyBlockItemCatalog.getInstance().byId(id);
        String name = entry != null ? entry.name
                : fallbackName != null ? fallbackName : ForgeFormat.displayName(id);
        return new ItemRef(id, entry != null ? entry.material : null, name, count);
    }
}
