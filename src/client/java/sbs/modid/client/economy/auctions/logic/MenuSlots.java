/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import net.minecraft.ChatFormatting;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.economy.prices.ItemPriceKey;

import java.util.List;

/** An open menu's own slots, without the player's inventory below them. */
public record MenuSlots(AbstractContainerMenu menu) implements FlipDeskFlow.Slots {
    @Override
    public int size() {
        return Math.max(0, menu.slots.size() - 36);
    }

    @Override
    public String name(int slot) {
        ItemStack stack = menu.getSlot(slot).getItem();
        return stack.isEmpty() ? "" : ChatFormatting.stripFormatting(stack.getHoverName().getString());
    }

    @Override
    public List<String> lore(int slot) {
        return ItemPriceKey.lore(menu.getSlot(slot).getItem());
    }
}
