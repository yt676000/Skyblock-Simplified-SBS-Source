/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.ui;

import sbs.modid.client.core.gui.GuiMouse;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.economy.auctions.logic.FlipDeskSell;
import sbs.modid.client.economy.auctions.logic.FlipDeskSell.Wish;
import sbs.modid.client.economy.auctions.ui.FlipDeskLayout.Rect;
import sbs.modid.client.helper.storage.StoragePageCard;
import sbs.modid.client.ui.component.SciFiSegmentedSwitch;
import sbs.modid.client.ui.component.SciFiTextField;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.List;
import java.util.function.Predicate;

/**
 * What the player sets to list an item on {@link AhFlipDesk}: the item, picked in their own
 * inventory, the price and the duration. It only holds the wish; no click in here reaches the
 * server.
 */
final class FlipDeskSellPanel {

    private static final int SLOTS = 36;
    private static final int MAIN = 27;
    private static final int LABEL_W = 34;
    /** Vanilla's slot grey, darkened: on the page's own near-black a black item cannot be seen. */
    private static final int CELL = 0xFF55555C;
    private static final int CELL_HOVER = 0xFF7A7A84;
    private static final int BOUGHT_FILL = 0xFF1F6B3A;
    private static final int FIELD_H = 15;
    private static final List<String> PRESETS = List.of("1h", "6h", "12h", "24h", "2d");

    private FlipDeskLayout.Sell parts;
    private SciFiTextField priceField;
    private SciFiTextField hoursField;
    private SciFiSegmentedSwitch presets;
    private String priceText = "";
    private String hoursText = Integer.toString(FlipDeskSell.MAX_HOURS);
    /** The longest time until the player picks another; 0 for an unreadable one, which keeps the menu's. */
    private int hours = FlipDeskSell.MAX_HOURS;
    /** The picked cell (27 main slots, then the hotbar, as every menu orders them), or -1. */
    private int pick = -1;
    private ItemStack picked = ItemStack.EMPTY;
    private String item = "";
    /** Cells holding something bought and not sold yet. */
    private final boolean[] bought = new boolean[SLOTS];

    void layout(FlipDeskLayout.Sell to) {
        parts = to;
        Rect f = to.fields();
        priceField = SciFiTextField.forRow(f.x() + LABEL_W, f.y(), Math.max(20, f.w() - LABEL_W), FIELD_H, "Price",
                "e.g. 4.4m", 18, () -> priceText, text -> priceText = text);
        int row = FlipDeskLayout.FIELD_ROW;
        int switchX = f.w() >= LABEL_W + SciFiSegmentedSwitch.widthFor(PRESETS) ? f.x() + LABEL_W : f.x();
        presets = new SciFiSegmentedSwitch(switchX, f.y() + row, FIELD_H, PRESETS, this::preset, index -> {
            hours = FlipDeskSell.PRESET_HOURS[index];
            hoursField.setValue("");
        });
        hoursField = SciFiTextField.forRow(f.x() + LABEL_W, f.y() + row * 2, Math.max(20, f.w() - LABEL_W), FIELD_H,
                "Hours", "or 1-" + FlipDeskSell.MAX_HOURS, 3, () -> hoursText, text -> {
                    hoursText = text;
                    if (!text.isBlank()) {
                        hours = FlipDeskSell.typedHours(text);
                    }
                });
    }

    private int preset() {
        for (int i = 0; i < FlipDeskSell.PRESET_HOURS.length; i++) {
            if (FlipDeskSell.PRESET_HOURS[i] == hours) {
                return i;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------ the wish

    /** What to list, for the open menu, or null without one. A picked item that moved is let go. */
    Wish wish(AbstractContainerScreen<?> screen) {
        if (pick >= 0 && !same(picked, stackAt(screen, pick))) {
            unpick();
        }
        int slot = pick < 0 || screen == null ? -1 : screen.getMenu().slots.size() - SLOTS + pick;
        return new Wish(slot, pick < 0 ? "" : name(picked), price(), hours);
    }

    /** Not every component: the server rewrites the lore of some items all the time. */
    private static boolean same(ItemStack a, ItemStack b) {
        return ItemStack.isSameItem(a, b) && a.getCount() == b.getCount() && name(a).equals(name(b));
    }

    long price() {
        return FlipDeskSell.price(priceText);
    }

    void setPrice(long coins) {
        priceText = coins > 0 ? Long.toString(coins) : "";
        if (priceField != null) {
            priceField.setValue(priceText);
        }
    }

    /** The item was handed to the menu, or is not where it was picked any more. */
    void unpick() {
        pick = -1;
        picked = ItemStack.EMPTY;
    }

    ItemStack pickedStack() {
        return picked;
    }

    /**
     * The item being listed: the picked one, else the menu's. True when it is another than before;
     * the old price is gone then, because it belonged to the other item.
     */
    boolean itemIs(String inMenu) {
        String now = pick >= 0 ? name(picked) : inMenu;
        // The menu may word it a little differently, with a stack size for one.
        if (now.isEmpty() || now.equals(item) || pick < 0 && !item.isEmpty() && now.contains(item)) {
            return false;
        }
        item = now;
        setPrice(0);
        return true;
    }

    /** Listed: the next item starts without this one's name and price. */
    void forget() {
        unpick();
        item = "";
        setPrice(0);
    }

    String item() {
        return item;
    }

    private static String name(ItemStack stack) {
        String text = ChatFormatting.stripFormatting(stack.getHoverName().getString());
        return text == null ? "" : text.trim();
    }

    private static ItemStack stackAt(AbstractContainerScreen<?> screen, int cell) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (screen != null) {
            AbstractContainerMenu menu = screen.getMenu();
            int slot = menu.slots.size() - SLOTS + cell;
            return slot >= 0 ? menu.getSlot(slot).getItem() : ItemStack.EMPTY;
        }
        return player == null ? ItemStack.EMPTY
                : player.getInventory().getItem(cell < MAIN ? cell + 9 : cell - MAIN);
    }

    /** Looks again which cells hold a bought flip; not per frame, it compares names. */
    void markBought(AbstractContainerScreen<?> screen, Predicate<String> isBought) {
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = stackAt(screen, i);
            bought[i] = !stack.isEmpty() && isBought.test(name(stack));
        }
    }

    // ------------------------------------------------------------------ drawing and input

    void draw(GuiGraphicsExtractor g, Font font, AbstractContainerScreen<?> screen, int mx, int my) {
        Rect f = parts.fields();
        int row = FlipDeskLayout.FIELD_ROW;
        int textY = f.y() + (FIELD_H - font.lineHeight) / 2 + 1;
        g.text(font, "Price", f.x(), textY, SBSTheme.TEXT_MUTED, false);
        if (presets.getX() > f.x()) {
            g.text(font, "Time", f.x(), textY + row, SBSTheme.TEXT_MUTED, false);
        }
        g.text(font, "Hours", f.x(), textY + row * 2, SBSTheme.TEXT_MUTED, false);
        GuiMouse.draw(priceField, g, mx, my);
        GuiMouse.draw(presets, g, mx, my);
        GuiMouse.draw(hoursField, g, mx, my);

        int cell = parts.cell();
        int hover = cellAt(mx, my);
        for (int i = 0; i < SLOTS; i++) {
            int x = parts.grid().x() + i % 9 * cell;
            int y = parts.grid().y() + i / 9 * cell;
            g.fill(x, y, x + cell - 1, y + cell - 1, i == pick ? SBSTheme.ACCENT
                    : i == hover ? CELL_HOVER : CELL);
            ItemStack stack = stackAt(screen, i);
            if (stack.isEmpty()) {
                continue;
            }
            if (bought[i]) {
                int frame = Math.max(2, cell / 12);
                g.fill(x, y, x + cell - 1, y + cell - 1, SBSTheme.TOGGLE_ON);
                g.fill(x + frame, y + frame, x + cell - 1 - frame, y + cell - 1 - frame,
                        i == pick ? SBSTheme.ACCENT : BOUGHT_FILL);
            }
            // Half steps: the item's pixels stay even at every GUI scale but the odd ones.
            float scale = Math.max(1F, (float) Math.floor((cell - 3) / 16F * 2) / 2);
            g.pose().pushMatrix();
            g.pose().translate(x + (cell - 1 - 16 * scale) / 2, y + (cell - 1 - 16 * scale) / 2);
            g.pose().scale(scale, scale);
            if (!bought[i]) {
                StoragePageCard.drawRarity(g, stack, 0, 0);
            }
            g.item(stack, 0, 0);
            g.itemDecorations(font, stack, 0, 0);
            g.pose().popMatrix();
        }
    }

    private int cellAt(double mx, double my) {
        Rect grid = parts.grid();
        return grid.contains(mx, my)
                ? ((int) my - grid.y()) / parts.cell() * 9 + ((int) mx - grid.x()) / parts.cell() : -1;
    }

    /** The inventory item under the cursor, or an empty stack. */
    ItemStack hovered(AbstractContainerScreen<?> screen, double mx, double my) {
        int cell = parts == null ? -1 : cellAt(mx, my);
        return cell < 0 ? ItemStack.EMPTY : stackAt(screen, cell);
    }

    /** A click on the panel; also moves the focus between its two inputs. */
    boolean click(AbstractContainerScreen<?> screen, MouseButtonEvent event, boolean doubled) {
        double mx = event.x();
        double my = event.y();
        Rect f = parts.fields();
        boolean inFields = f.contains(mx, my) && mx >= f.x() + LABEL_W;
        int row = ((int) my - f.y()) / FlipDeskLayout.FIELD_ROW;
        priceField.setFocused(inFields && row == 0);
        hoursField.setFocused(inFields && row == 2);
        if (focused() != null) {
            focused().mouseClicked(event, doubled);
            return true;
        }
        if (presets.mouseClicked(event, doubled)) {
            return true;
        }
        int cell = cellAt(mx, my);
        if (cell >= 0) {
            ItemStack stack = stackAt(screen, cell);
            if (stack.isEmpty() || cell == pick) {
                unpick();
            } else {
                pick = cell;
                picked = stack.copy();
            }
        }
        return parts.panel().contains(mx, my);
    }

    SciFiTextField focused() {
        return priceField == null ? null : priceField.isFocused() ? priceField
                : hoursField.isFocused() ? hoursField : null;
    }

    void blur() {
        if (priceField != null) {
            priceField.setFocused(false);
            hoursField.setFocused(false);
        }
    }
}
