/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.ui;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import sbs.modid.client.core.player.PetIconCache;
import sbs.modid.client.economy.recipe.logic.SkyBlockItemCatalog;
import sbs.modid.client.economy.recipe.logic.SkyBlockItemIcons;
import sbs.modid.client.economy.recipe.model.ItemWikiLinks;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The icon for an item known by its name alone, reforge, stars and pet level included. */
final class FlipDeskIcons {

    private static final Pattern PET = Pattern.compile("^\\[Lvl [0-9]+] ([A-Za-z' -]+)|^([A-Za-z' -]+) Pet$");
    /** Icons arrive over the network, so an unknown one is asked for again. */
    private static final long RETRY_MS = 5_000L;
    private static final int MAX = 500;

    private record Known(ItemStack icon, long at) {
    }

    private static final Map<String, Known> ICONS = new HashMap<>();

    private FlipDeskIcons() {
    }

    /** Shared, never mutate; empty while there is none. */
    static ItemStack of(String name) {
        long now = System.currentTimeMillis();
        Known known = ICONS.get(name);
        if (known == null || known.icon().isEmpty() && now - known.at() > RETRY_MS) {
            if (ICONS.size() >= MAX) {
                ICONS.clear();
            }
            known = new Known(find(name), now);
            ICONS.put(name, known);
        }
        return known.icon();
    }

    private static ItemStack find(String name) {
        Matcher pet = PET.matcher(name);
        if (pet.find()) {
            String type = (pet.group(1) != null ? pet.group(1) : pet.group(2)).trim().replace("'", "");
            ItemStack icon = PetIconCache.getInstance().iconOrFallback(type);
            return PetIconCache.getInstance().hasFetched(type) ? icon : ItemStack.EMPTY;
        }
        String clean = ItemWikiLinks.cleanName(name);
        SkyBlockItemCatalog.Entry entry = SkyBlockItemCatalog.getInstance().byName(clean);
        if (entry == null) { // a reforge the list of them does not know, such as "Pitchin'"
            entry = SkyBlockItemCatalog.getInstance().byName(clean.substring(clean.indexOf(' ') + 1));
        }
        ItemStack icon = entry == null ? ItemStack.EMPTY
                : SkyBlockItemIcons.getInstance().iconShared(entry.id, entry.name, 1);
        return icon == null || icon.is(Items.BARRIER) ? ItemStack.EMPTY : icon;
    }
}
