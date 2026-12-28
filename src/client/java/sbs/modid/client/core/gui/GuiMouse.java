/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import sbs.modid.client.core.mixin.GuiGraphicsMouseAccessor;

/**
 * Draws a widget with a cursor of the caller's choice. Since Minecraft 26.4 a widget asks the graphics
 * object for the cursor instead of being told, so a widget inside a scaled or moved panel would look
 * for it in the wrong place.
 */
public final class GuiMouse {

    private GuiMouse() {
    }

    /** Draws {@code widget} as if the cursor were at {@code mouseX, mouseY}. */
    public static void draw(Renderable widget, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        GuiGraphicsMouseAccessor cursor = (GuiGraphicsMouseAccessor) g;
        int realX = cursor.skyblockSimplified$mouseX();
        int realY = cursor.skyblockSimplified$mouseY();
        cursor.skyblockSimplified$setMouseX(mouseX);
        cursor.skyblockSimplified$setMouseY(mouseY);
        try {
            widget.extractRenderState(g);
        } finally {
            cursor.skyblockSimplified$setMouseX(realX);
            cursor.skyblockSimplified$setMouseY(realY);
        }
    }
}
