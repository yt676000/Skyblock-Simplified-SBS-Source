/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.item.SkyblockItem;

/**
 * How much Chum the player carries: every inventory stack whose SkyBlock id is {@code CHUM},
 * summed once a second while fishing. Chum in sacks is not counted, and the Chum Bucket or
 * Chumcap Bucket's own bonus timer is not read yet (its messages are not captured in this tree).
 */
public final class ChumCounter {

    public static final String CHUM_ID = "CHUM";
    private static final ChumCounter INSTANCE = new ChumCounter();
    private static final int CHECK_TICKS = 20;

    private int count;
    private int ticks;

    private ChumCounter() {
    }

    public static ChumCounter getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.FishingSettings cfg() {
        return ConfigManager.getInstance().get().fishing;
    }

    public static boolean on() {
        SBSConfig.FishingSettings cfg = cfg();
        return cfg.enabled && cfg.chumCounter;
    }

    /** Chum in the inventory at the last check. */
    public int count() {
        return count;
    }

    public void onClientTick() {
        if (++ticks % CHECK_TICKS != 0) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            count = 0;
            return;
        }
        Inventory inventory = player.getInventory();
        int sum = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && CHUM_ID.equals(SkyblockItem.id(stack))) {
                sum += stack.getCount();
            }
        }
        count = sum;
    }

    public void onWorldChange() {
        count = 0;
    }
}
