/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.crafthelper.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import sbs.modid.client.economy.crafthelper.logic.CraftHelper;
import sbs.modid.client.economy.crafthelper.logic.CraftPins;
import sbs.modid.client.economy.crafthelper.logic.CraftTree;
import sbs.modid.client.economy.crafthelper.model.CraftNode;
import sbs.modid.client.economy.recipe.model.ItemRef;
import sbs.modid.client.economy.recipe.model.SbsRecipe;
import sbs.modid.client.ui.component.SciFiScrollbar;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * One Craft Helper tree on screen: a header (icon, name, {@code - n +}, an action on the right), the
 * rows with their tree lines, a draggable scrollbar, and the recipe list a row opens when its item has
 * several recipes. Clicking an item's name opens its recipe, clicking left of it folds the row. Each
 * row's cross, or a right-click anywhere on it, takes it out of the tree; while any row
 * is removed, a line under the tree opens the list to put them back. The HUD card and the Recipe Viewer's Tree view each own one, in their own
 * coordinate space - the HUD maps the mouse through its transform before calling in.
 *
 * <p>Everything a frame draws comes from {@link CraftHelper.Model}, built on change; this class only
 * positions and draws it. The header's few widths are measured once per model version.
 *
 * <p>Both lists are one popup and follow the popup checklist in {@code ui/AGENTS.md}: drawn after the rows, offered
 * every click first, opaque, and the host suppresses its own hover tooltips while it is open.
 */
public final class CraftTreePanel {

    public static final int HEADER = 18;
    private static final int PAD = 4;
    private static final int GUTTER = SciFiScrollbar.WIDTH + 3;

    private static final Component MINUS = Component.literal("−");
    private static final Component PLUS = Component.literal("+");
    private static final Component CLOSE = Component.literal("✖");
    /** Not the ✖ of a missing ingredient: on a row that already means "not held". */
    static final Component REMOVE = Component.literal("×");
    private static final Component ALL_REMOVED = Component.literal("Every ingredient is removed.");

    /** What the right end of the header does. */
    public enum Action {
        /** HUD: closes the panel. */
        CLOSE,
        /** Viewer: puts this tree on the HUD, or takes it off. */
        HUD_TOGGLE
    }

    private final Action action;
    /** Opens an item's recipe: beside the menu for the card, in place for the viewer. */
    private final Consumer<ItemRef> openRecipe;
    private final SciFiScrollbar bar = new SciFiScrollbar();
    private int scroll;

    // Layout of the last frame, in the caller's coordinates.
    private int x;
    private int y;
    private int w;
    private int h;
    private int rowsTop;
    private int lineH;
    private int visibleRows;
    private CraftHelper.Model model;

    // Header layout, measured once per model version.
    private long laidOut = -1;
    private Component quantityText;
    private int minusX;
    private int quantityX;
    private int plusX;
    private int actionX;
    private int actionW;
    private int minusW;
    private int plusW;
    private int removeW;
    private Component actionText;
    private boolean actionOn;

    // The popup: the recipes of a row, or the removed rows.
    private boolean menuOpen;
    private int menuCurrent;
    private IntConsumer menuPick = index -> { };
    private List<Component> menuLines = List.of();
    private int menuX;
    private int menuY;
    private int menuW;

    public CraftTreePanel(Action action, Consumer<ItemRef> openRecipe) {
        this.action = action;
        this.openRecipe = openRecipe;
    }

    /** Whether the recipe list is open; the host suppresses its tooltips while it is. */
    public boolean popupOpen() {
        return menuOpen;
    }

    /** Back to the top and the list closed - on a new item. */
    public void reset() {
        scroll = 0;
        menuOpen = false;
    }

    /** Height the panel wants for {@code rows} visible rows. */
    public static int heightFor(int rows) {
        return HEADER + PAD + rows * (Minecraft.getInstance().font.lineHeight + 2) + PAD;
    }

    // ------------------------------------------------------------------ render

    /**
     * Draws {@code model} into the box. {@code interactive} is false on the bare HUD, where there is
     * no cursor: hover states and the popup are skipped, the bar is only an indicator.
     */
    public void render(GuiGraphicsExtractor g, CraftHelper.Model model, int x, int y, int w, int h,
                       int mouseX, int mouseY, boolean interactive) {
        Font font = Minecraft.getInstance().font;
        if (this.model == null || model == null || !this.model.id().equals(model.id())) {
            reset();
        }
        this.model = model;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.lineH = font.lineHeight + 2;
        this.rowsTop = y + HEADER + PAD;
        boolean restoreLine = model != null && model.removedText() != null;
        this.visibleRows = Math.max(1, (y + h - PAD - rowsTop) / lineH - (model == null ? 0 : model.footerLines()));
        if (model == null) {
            return;
        }
        layoutHeader(font, model);
        drawHeader(g, font, model, mouseX, mouseY, interactive);

        List<CraftHelper.RenderRow> rows = model.rows();
        int maxScroll = Math.max(0, rows.size() - visibleRows);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        int barX = x + w - PAD - SciFiScrollbar.WIDTH;
        bar.set(barX, rowsTop, visibleRows * lineH, rows.size(), visibleRows);

        if (rows.size() == 1 && model.root().children().isEmpty()) {
            boolean allRemoved = restoreLine && model.root().stop() == CraftNode.Stop.NONE;
            g.text(font, allRemoved ? ALL_REMOVED : Component.literal(model.root().emptyReason()), x + PAD,
                    rowsTop + lineH, SBSTheme.TEXT_MUTED);
        }
        int left = x + PAD;
        int right = x + w - PAD - GUTTER;
        // The crosses have their own column, so a long name never runs into one.
        int textRight = interactive ? removeLeft() : right;
        g.enableScissor(left, rowsTop, right, rowsTop + visibleRows * lineH);
        int end = Math.min(rows.size(), scroll + visibleRows);
        for (int i = scroll; i < end; i++) {
            CraftHelper.RenderRow row = rows.get(i);
            int ry = rowsTop + (i - scroll) * lineH;
            boolean hovered = interactive && !menuOpen && mouseX >= left && mouseX < right
                    && mouseY >= ry && mouseY < ry + lineH;
            if (hovered) {
                g.fill(left, ry, right, ry + lineH, SBSTheme.CARD_BG_HOVER);
            }
            int ty = ry + 1;
            if (interactive && removable(row)) {
                g.text(font, REMOVE, textRight + 3, ty, hovered && mouseX >= textRight ? SBSTheme.ACCENT_BRIGHT
                        : hovered ? CraftHelper.MISSING : SBSTheme.TEXT_MUTED);
            }
            g.enableScissor(left, ry, textRight, ry + lineH);
            g.text(font, row.connectors(), left, ty, SBSTheme.TEXT_MUTED);
            g.text(font, row.marker(), left + row.markerX(), ty, SBSTheme.ACCENT);
            g.text(font, row.mark(), left + row.markX(), ty, row.markColor());
            g.text(font, row.counts(), left + row.countsX(), ty, row.countsColor());
            g.text(font, row.name(), left + row.nameX(), ty,
                    hovered && onName(row, mouseX - left) ? SBSTheme.ACCENT_BRIGHT : row.nameColor());
            if (row.recipeTag() != null) {
                g.text(font, row.recipeTag(), left + row.recipeTagX(), ty,
                        row.row().node().recipeCount() > 1 ? SBSTheme.ACCENT : SBSTheme.TEXT_MUTED);
            }
            g.disableScissor();
        }
        g.disableScissor();
        if (restoreLine) {
            int ry = rowsTop + visibleRows * lineH;
            boolean hovered = interactive && !menuOpen && mouseX >= left && mouseX < right
                    && mouseY >= ry && mouseY < ry + lineH;
            g.text(font, model.removedText(), left, ry + 1, hovered ? SBSTheme.ACCENT_BRIGHT
                    : interactive ? SBSTheme.ACCENT : SBSTheme.TEXT_MUTED);
        }
        if (model.note() != null) {
            g.text(font, model.note(), left, rowsTop + (visibleRows + model.footerLines() - 1) * lineH + 1,
                    SBSTheme.TEXT_MUTED);
        }
        bar.render(g, scroll, interactive ? mouseX : Integer.MIN_VALUE, interactive ? mouseY : Integer.MIN_VALUE);

        if (interactive && menuOpen) {
            drawMenu(g, font, mouseX, mouseY);
        }
    }

    /**
     * Every row but the top one can be taken out of the tree. On the HUD card the top row's cross
     * takes the item itself off the card, finished or not.
     */
    private boolean removable(CraftHelper.RenderRow row) {
        return row.row().depth() > 0 || action == Action.CLOSE;
    }

    /** Whether a point this far into the row is on the item's name, which opens its recipe. */
    private boolean onName(CraftHelper.RenderRow row, double localX) {
        return localX >= row.nameX() && localX < removeLeft() - (x + PAD)
                && (row.recipeTag() == null || localX < row.recipeTagX())
                && !CraftTree.COINS.equals(row.row().node().id());
    }

    /** Where the column of remove crosses starts; it ends where the rows do. */
    private int removeLeft() {
        return x + w - PAD - GUTTER - removeW - 6;
    }

    private void layoutHeader(Font font, CraftHelper.Model model) {
        boolean on = model.id().equals(CraftPins.getInstance().shown());
        if (laidOut == model.version() && actionOn == on) {
            return;
        }
        laidOut = model.version();
        actionOn = on;
        actionText = action == Action.CLOSE ? CLOSE
                : Component.literal(on ? "On HUD ✔" : "Show on HUD");
        actionW = font.width(actionText);
        quantityText = Component.literal(Integer.toString(model.quantity()));
        // Right to left, relative to the panel's right edge: action, gap, +, quantity, -.
        minusW = font.width(MINUS);
        plusW = font.width(PLUS);
        removeW = font.width(REMOVE);
        actionX = actionW + PAD;
        plusX = actionX + 10 + plusW;
        quantityX = plusX + 4 + font.width(quantityText);
        minusX = quantityX + 4 + minusW;
    }

    private void drawHeader(GuiGraphicsExtractor g, Font font, CraftHelper.Model model, int mouseX, int mouseY,
                            boolean interactive) {
        g.item(model.icon().displayStack(), x + PAD, y + 1);
        int ty = y + (HEADER - font.lineHeight) / 2 + 1;
        int right = x + w;
        int titleRight = right - minusX - 6;
        g.enableScissor(x + PAD + 20, y, titleRight, y + HEADER);
        g.text(font, model.title(), x + PAD + 20, ty, model.titleColor());
        g.disableScissor();
        drawControl(g, font, MINUS, minusW, right - minusX, ty, mouseX, mouseY, interactive, SBSTheme.TEXT);
        g.text(font, quantityText, right - quantityX, ty, SBSTheme.TEXT);
        drawControl(g, font, PLUS, plusW, right - plusX, ty, mouseX, mouseY, interactive, SBSTheme.TEXT);
        drawControl(g, font, actionText, actionW, right - actionX, ty, mouseX, mouseY, interactive,
                action == Action.CLOSE ? CraftHelper.MISSING : (actionOn ? CraftHelper.DONE : SBSTheme.ACCENT));
        g.fill(x + PAD, y + HEADER, x + w - PAD, y + HEADER + 1, SBSTheme.CARD_BORDER);
    }

    private static void drawControl(GuiGraphicsExtractor g, Font font, Component text, int textW, int cx, int ty,
                                    int mouseX, int mouseY, boolean interactive, int color) {
        boolean hover = interactive && mouseX >= cx - 2 && mouseX < cx + textW + 2
                && mouseY >= ty - 3 && mouseY < ty + font.lineHeight + 2;
        g.text(font, text, cx, ty, hover ? SBSTheme.ACCENT_BRIGHT : color);
    }

    private void drawMenu(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        int menuH = menuLines.size() * lineH + 4;
        SciFiRender.roundedRectWithBorder(g, menuX, menuY, menuW, menuH, SBSTheme.CORNER_RADIUS,
                SBSTheme.CARD_BG | 0xFF000000, SBSTheme.ACCENT);
        for (int i = 0; i < menuLines.size(); i++) {
            int ly = menuY + 2 + i * lineH;
            boolean hover = mouseX >= menuX && mouseX < menuX + menuW && mouseY >= ly && mouseY < ly + lineH;
            if (hover) {
                g.fill(menuX + 1, ly, menuX + menuW - 1, ly + lineH, SBSTheme.CARD_BG_HOVER | 0xFF000000);
            }
            g.text(font, menuLines.get(i), menuX + 4, ly + 1, i == menuCurrent ? CraftHelper.DONE : SBSTheme.TEXT);
        }
    }

    // ------------------------------------------------------------------ input

    /** A click in the panel's coordinates. Returns whether it was consumed. */
    public boolean click(double mx, double my, int button) {
        if (model == null) {
            return false;
        }
        if (menuOpen) {
            pickFromMenu(mx, my);
            return true;    // a click outside the open list closes it and does nothing else
        }
        if (mx < x || mx >= x + w || my < y || my >= y + h) {
            return false;
        }
        if (button == 1) {
            CraftHelper.RenderRow row = rowAt(my);
            if (row != null && removable(row)) {
                remove(row);
            }
            return true;
        }
        if (button != 0) {
            return true;
        }
        if (bar.handleClick(mx, my, scroll, value -> scroll = value)) {
            return true;
        }
        if (my < y + HEADER + 1) {
            headerClick(mx);
            return true;
        }
        int restoreTop = rowsTop + visibleRows * lineH;
        if (model.removedText() != null && my >= restoreTop && my < restoreTop + lineH) {
            openRestoreMenu(restoreTop);
            return true;
        }
        CraftHelper.RenderRow row = rowAt(my);
        if (row != null) {
            rowClick(row, mx - (x + PAD), rowsTop + (int) ((my - rowsTop) / lineH) * lineH);
        }
        return true;
    }

    private CraftHelper.RenderRow rowAt(double my) {
        int index = scroll + (int) ((my - rowsTop) / lineH);
        return my >= rowsTop && index < model.rows().size() && index < scroll + visibleRows
                ? model.rows().get(index) : null;
    }

    private void remove(CraftHelper.RenderRow row) {
        if (row.row().depth() == 0) {
            CraftPins.getInstance().removePin(model.id());
        } else {
            CraftPins.getInstance().removeRow(model.id(), row.row().itemKey());
        }
    }

    private void headerClick(double mx) {
        int right = x + w;
        String id = model.id();
        if (hit(mx, right - actionX, actionW)) {
            if (action == Action.CLOSE || actionOn) {
                CraftPins.getInstance().show(null);
            } else {
                CraftPins.getInstance().show(id);
            }
        } else if (hit(mx, right - plusX, plusW)) {
            ensurePinned(id);
            CraftPins.getInstance().addQuantity(id, 1);
        } else if (hit(mx, right - minusX, minusW)) {
            CraftPins.getInstance().addQuantity(id, -1);
        }
    }

    private static void ensurePinned(String id) {
        if (!CraftPins.getInstance().isPinned(id)) {
            CraftPins.getInstance().togglePin(id);
        }
    }

    private static boolean hit(double mx, int left, int width) {
        return mx >= left - 3 && mx < left + width + 3;
    }

    private void rowClick(CraftHelper.RenderRow row, double localX, int rowY) {
        CraftNode node = row.row().node();
        double right = w - PAD * 2 - GUTTER;
        if (removable(row) && localX >= removeLeft() - (x + PAD) && localX < right) {
            remove(row);
            return;
        }
        if (row.recipeTag() != null && node.recipeCount() > 1 && localX >= row.recipeTagX()) {
            openRecipeMenu(node, rowY);
            return;
        }
        if (onName(row, localX)) {
            openRecipe.accept(CraftHelper.itemRef(node.id(), node.name()));
            return;
        }
        if (row.row().expandable()) {
            CraftHelper.getInstance().toggle(model.id(), node.path());
        }
    }

    private void openRecipeMenu(CraftNode node, int rowY) {
        List<SbsRecipe> recipes = CraftHelper.getInstance().candidates(node.id());
        List<String> lines = new ArrayList<>(recipes.size());
        for (int i = 0; i < recipes.size(); i++) {
            StringBuilder text = new StringBuilder().append(i + 1).append(": ");
            List<ItemRef> ingredients = recipes.get(i).ingredients;
            for (int j = 0; j < ingredients.size(); j++) {
                ItemRef ingredient = ingredients.get(j);
                text.append(j == 0 ? "" : ", ").append(ingredient.count).append("x ").append(ingredient.name);
            }
            lines.add(text.toString());
        }
        openMenu(lines, node.recipeIndex(), rowY,
                index -> CraftPins.getInstance().chooseRecipe(node.id(), index));
    }

    /** "Restore All", then the removed rows, newest first, as many as the panel has room for. */
    private void openRestoreMenu(int rowY) {
        String rootId = model.id();
        List<String> keys = CraftPins.getInstance().removed(rootId).reversed();
        int room = Math.max(1, (h - 4) / lineH - 1);
        List<String> lines = new ArrayList<>();
        lines.add("Restore All");
        for (int i = 0; i < Math.min(room, keys.size()); i++) {
            lines.add(CraftHelper.removedName(keys.get(i)));
        }
        openMenu(lines, -1, rowY, index ->
                CraftPins.getInstance().restoreRow(rootId, index == 0 ? null : keys.get(index - 1)));
    }

    /** Opens the popup beside the row at {@code rowY}; {@code pick} gets the index of a chosen line. */
    private void openMenu(List<String> texts, int current, int rowY, IntConsumer pick) {
        if (texts.isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        List<Component> lines = new ArrayList<>(texts.size());
        int width = 0;
        for (String text : texts) {
            String line = font.plainSubstrByWidth(text, Math.max(60, w - 12));
            lines.add(Component.literal(line));
            width = Math.max(width, font.width(line));
        }
        menuOpen = true;
        menuCurrent = current;
        menuPick = pick;
        menuLines = List.copyOf(lines);
        menuW = Math.min(width + 8, w - 4);
        menuX = x + w - menuW - 2;
        int menuH = lines.size() * lineH + 4;
        menuY = rowY + lineH;
        if (menuY + menuH > y + h) {
            menuY = Math.max(y, rowY - menuH);
        }
    }

    private void pickFromMenu(double mx, double my) {
        if (mx >= menuX && mx < menuX + menuW && my >= menuY + 2) {
            int index = (int) ((my - menuY - 2) / lineH);
            if (index >= 0 && index < menuLines.size()) {
                menuPick.accept(index);
            }
        }
        menuOpen = false;
    }

    /** Wheel over the panel scrolls it. */
    public boolean scroll(double mx, double my, double amount) {
        if (model == null || mx < x || mx >= x + w || my < y || my >= y + h) {
            return false;
        }
        if (!menuOpen) {
            int max = Math.max(0, model.rows().size() - visibleRows);
            scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(amount) * 3));
        }
        return true;
    }

    public boolean drag(double my) {
        return bar.handleDrag(my, value -> scroll = value);
    }

    public boolean release() {
        return bar.release();
    }

    /** Escape closes the recipe list first; returns whether it did. */
    public boolean escape() {
        if (!menuOpen) {
            return false;
        }
        menuOpen = false;
        return true;
    }
}
