/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.inventory.Slot;

/** Draws under one slot's item, in menu space. {@code ItemRarityMixin} puts it on every container screen. */
public interface SlotTint {

    void skyblockSimplified$tintSlot(GuiGraphicsExtractor g, Slot slot);
}
