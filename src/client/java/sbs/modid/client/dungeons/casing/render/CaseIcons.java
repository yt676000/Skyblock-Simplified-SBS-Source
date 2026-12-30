/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.render;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import sbs.modid.client.economy.recipe.logic.SkyBlockItemIcons;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Drops as item stacks that look like the real ones: SBS's item icon, with the custom data Hypixel's own
 * stack has, so the player's texture packs change them here too.
 *
 * <p>Pets and attribute shards are in the item data under {@code PET_<id without level>}.
 */
final class CaseIcons {

    // Render thread only.
    private static final Map<String, ItemStack> CACHE = new HashMap<>();
    private static ItemStack[] treasure;

    private CaseIcons() {
    }

    /** @param id an id from the drop lists: {@code NECRON_HANDLE}, {@code ULTIMATE_WISE;1}, {@code SPIRIT;4} */
    static ItemStack of(String id) {
        ItemStack cached = CACHE.get(id);
        if (cached != null) {
            return cached;
        }
        int split = id.indexOf(';');
        boolean pet = CaseOpeningView.pet(id);
        boolean shard = id.startsWith("ATTRIBUTE_SHARD_");
        ItemStack icon = split < 0 ? SkyBlockItemIcons.getInstance().icon(id, null, 1)
                : pet || shard ? SkyBlockItemIcons.getInstance().icon("PET_" + id.substring(0, split), null, 1)
                : new ItemStack(Items.ENCHANTED_BOOK);
        if (icon.is(Items.BARRIER)) {
            // Not known, or not yet: the item data may still be loading, so this is not kept.
            return new ItemStack(shard ? Items.PRISMARINE_SHARD : pet ? Items.BONE : Items.CHEST);
        }
        icon.set(DataComponents.CUSTOM_DATA, CustomData.of(data(id)));
        CACHE.put(id, icon);
        return icon;
    }

    /** What texture packs look at: the id, and the enchantment, shard or pet behind a shared one. */
    static CompoundTag data(String id) {
        CompoundTag tag = new CompoundTag();
        int split = id.indexOf(';');
        if (split < 0) {
            tag.putString("id", id);
            return tag;
        }
        String base = id.substring(0, split);
        int level = Integer.parseInt(id.substring(split + 1));
        CompoundTag inner = new CompoundTag();
        if (CaseOpeningView.pet(id)) {
            tag.putString("id", "PET");
            tag.putString("petInfo", "{\"type\":\"" + base + "\",\"tier\":\""
                    + (level >= 4 ? "LEGENDARY" : "EPIC") + "\"}");
        } else if (base.startsWith("ATTRIBUTE_SHARD_")) {
            tag.putString("id", "ATTRIBUTE_SHARD");
            inner.putInt(base.substring("ATTRIBUTE_SHARD_".length()).toLowerCase(Locale.ROOT), level);
            tag.put("attributes", inner);
        } else {
            tag.putString("id", "ENCHANTED_BOOK");
            inner.putInt(base.toLowerCase(Locale.ROOT), level);
            tag.put("enchantments", inner);
        }
        return tag;
    }

    /** Things to throw around, the game's own items. */
    static ItemStack treasure(int index) {
        if (treasure == null) {
            treasure = new ItemStack[]{new ItemStack(Items.GOLD_NUGGET), new ItemStack(Items.GOLD_INGOT),
                    new ItemStack(Items.EMERALD), new ItemStack(Items.GOLD_NUGGET), new ItemStack(Items.DIAMOND),
                    new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.AMETHYST_SHARD)};
        }
        return treasure[index % treasure.length];
    }
}
