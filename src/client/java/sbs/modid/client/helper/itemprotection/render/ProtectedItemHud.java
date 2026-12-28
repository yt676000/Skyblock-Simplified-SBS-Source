/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.itemprotection.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Inventory;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.helper.itemprotection.logic.ItemProtection;
import sbs.modid.client.helper.itemprotection.logic.ProtectedItems;
import sbs.modid.client.helper.itemprotection.model.IndicatorStyle;
import sbs.modid.client.ui.render.SlotDecorations;

/**
 * Item Protection's marker on the HUD hotbar, so a protected item is recognisable without opening
 * the inventory - the hotbar is where the drop key acts. Same style and same colour as the marker
 * in menus ({@link ProtectedItemDecorator}), at a size of its own: the hotbar is always on screen,
 * so its marker may be smaller than the one in a menu.
 */
public final class ProtectedItemHud {

    /** Distance between two hotbar slot origins. */
    private static final int SLOT_PITCH = 20;
    /** Half the hotbar's width, used to find its left edge from the screen centre. */
    private static final int HOTBAR_HALF_WIDTH = 91;
    private static final int ITEM_SIZE = 16;
    /** The frame's side: one pixel outside the item all round. */
    private static final int FRAME_SIZE = ITEM_SIZE + 2;
    /** The size range of the setting; a hand-edited value outside it is pulled back in. */
    private static final int MIN_SIZE = 50;
    private static final int FULL_SIZE = 100;
    /** Arm length of a corner at the smallest size - the shortest that still reads as a corner. */
    private static final int MIN_ARM = 3;

    private ProtectedItemHud() {
    }

    /** Called from the HUD hotbar render hook, once per frame. */
    public static void renderHotbar(GuiGraphicsExtractor g) {
        SBSConfig.ItemProtectionSettings cfg = ConfigManager.getInstance().get().itemProtection;
        if (!cfg.indicator || !cfg.hotbarIndicator || !ItemProtection.enabled()
                || Minecraft.getInstance().player == null || ProtectedItems.getInstance().isEmpty()) {
            return;
        }
        IndicatorStyle style = cfg.indicatorStyle == null ? IndicatorStyle.BOTH : cfg.indicatorStyle;
        int color = ProtectedItemDecorator.color(cfg);
        int size = clampSize(cfg.hotbarIndicatorSize);
        int arm = cornerArm(size);
        Inventory inventory = Minecraft.getInstance().player.getInventory();
        int leftEdge = g.guiWidth() / 2 - HOTBAR_HALF_WIDTH + 3;
        int y = g.guiHeight() - ITEM_SIZE - 3;
        for (int slot = 0; slot < 9; slot++) {
            if (!ItemProtection.isProtected(inventory.getItem(slot))) {
                continue;
            }
            int x = leftEdge + slot * SLOT_PITCH;
            if (style.drawsBorder()) {
                if (size == FULL_SIZE) {
                    SlotDecorations.box(g, x, y, 0, color);
                } else {
                    corners(g, x - 1, y - 1, arm, color);
                }
            }
            if (style.drawsIcon()) {
                shield(g, x, y, size, color);
            }
        }
    }

    static int clampSize(int percent) {
        return Math.max(MIN_SIZE, Math.min(FULL_SIZE, percent));
    }

    /**
     * How long each side of a corner is, in pixels: {@link #MIN_ARM} at the smallest size, and half
     * the frame at 100 %, where the corners meet and the frame is closed. The frame stays around the
     * item instead of shrinking onto it, where it would cross the icon.
     */
    static int cornerArm(int size) {
        int full = FRAME_SIZE / 2;
        return MIN_ARM + (full - MIN_ARM) * (clampSize(size) - MIN_SIZE) / (FULL_SIZE - MIN_SIZE);
    }

    private static void corners(GuiGraphicsExtractor g, int x, int y, int arm, int color) {
        int right = x + FRAME_SIZE;
        int bottom = y + FRAME_SIZE;
        // The upright of each corner starts one pixel in, so a translucent colour never doubles up.
        g.fill(x, y, x + arm, y + 1, color);
        g.fill(x, y + 1, x + 1, y + arm, color);
        g.fill(right - arm, y, right, y + 1, color);
        g.fill(right - 1, y + 1, right, y + arm, color);
        g.fill(x, bottom - 1, x + arm, bottom, color);
        g.fill(x, bottom - arm, x + 1, bottom - 1, color);
        g.fill(right - arm, bottom - 1, right, bottom, color);
        g.fill(right - 1, bottom - arm, right, bottom - 1, color);
    }

    /** The shield at {@code size} percent, held in the slot's top-left corner. */
    private static void shield(GuiGraphicsExtractor g, int x, int y, int size, int color) {
        if (size == FULL_SIZE) {
            ProtectedItemIcon.draw(g, x, y, color);
            return;
        }
        float scale = size / 100.0f;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        ProtectedItemIcon.draw(g, 0, 0, color);
        g.pose().popMatrix();
    }
}
