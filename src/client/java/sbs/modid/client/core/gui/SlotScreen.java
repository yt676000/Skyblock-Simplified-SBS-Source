/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import sbs.modid.client.core.mixin.AbstractContainerScreenAccessor;

/**
 * What SBS needs from a container screen since Minecraft 26.4, where every slot is a widget of its own:
 * the screen no longer keeps the hovered slot, places the widgets once, and draws them in screen space.
 * {@code ContainerSlotsMixin} puts this on every container screen.
 */
public interface SlotScreen {

    /** The slot under the cursor, or {@code null}; also {@code null} while something covers the menu. */
    Slot skyblockSimplified$slotUnderCursor();

    /** Moves the slot widgets to the screen's current {@code leftPos} and {@code topPos}. */
    void skyblockSimplified$placeSlots();

    static Slot hovered(Object screen) {
        return screen instanceof SlotScreen slots ? slots.skyblockSimplified$slotUnderCursor() : null;
    }

    /** Runs {@code draw} with the menu's top left corner as the origin, the space {@code Slot.x} is in. */
    static void inMenuSpace(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, Runnable draw) {
        AbstractContainerScreenAccessor bounds = (AbstractContainerScreenAccessor) screen;
        g.pose().pushMatrix();
        g.pose().translate(bounds.skyblockSimplified$leftPos(), bounds.skyblockSimplified$topPos());
        try {
            draw.run();
        } finally {
            g.pose().popMatrix();
        }
    }
}
