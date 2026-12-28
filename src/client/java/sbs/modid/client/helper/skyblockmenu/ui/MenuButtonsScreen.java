/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.skyblockmenu.ui;

import sbs.modid.client.core.keybind.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.economy.recipe.logic.SkyBlockItemIcons;
import sbs.modid.client.helper.skyblockmenu.logic.MenuButtons;
import sbs.modid.client.helper.skyblockmenu.model.MenuButton;
import sbs.modid.client.ui.component.SciFiButton;
import sbs.modid.client.ui.component.SciFiScrollbar;
import sbs.modid.client.ui.render.RowText;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The SkyBlock Menu Buttons editor: a 6x9 map of Hypixel's {@code SkyBlock Menu} beside the list of
 * the player's buttons.
 *
 * <p>The map shows Hypixel's own slots greyed out (named in their tooltip), the free slots as empty
 * cells and the player's buttons with their icons. Clicking an empty cell starts a new button on it;
 * clicking a button selects it, clicking it again edits it, and dragging one moves it to another
 * free slot (two buttons swap). The list does the same for anyone
 * not using the mouse - every row, the toolbar under it, the presets and New are focusable widgets,
 * so the whole screen is reachable by keyboard. Reordering is the toolbar's Up / Down.
 *
 * <p>Every change is saved at once; there is no Apply step. Deleting asks for a second click on the
 * same control, because a button is something the player built by hand.
 *
 * <p>Layout is derived from the viewport each {@link #init}: the panel never exceeds the screen,
 * and the map's cell size shrinks to what fits (icons are scaled down with it) so that the map and
 * the list sit side by side even at 320x180.
 */
public final class MenuButtonsScreen extends Screen {

    private static final int PANEL_MAX_W = 520;
    private static final int PANEL_MAX_H = 300;
    private static final int MAX_CELL = 18;
    private static final int MIN_CELL = 10;
    private static final int GAP = 6;
    private static final int ROW_H = 16;
    private static final int TOOL_H = 14;
    private static final int LIST_MIN_W = 120;

    private final Screen parent;
    private final SciFiScrollbar scrollbar = new SciFiScrollbar();

    private MenuButton selected;
    private boolean confirmDelete;
    private int listScroll;
    private String status = "";

    /** The map button held down with the mouse, the slot it was taken from and its icon; else null. */
    private MenuButton pressed;
    private int pressedSlot;
    private String pressedIcon;

    // Layout, recomputed by init().
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int header;
    private int pad;
    private int gridX;
    private int gridY;
    private int cell;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int toolY;
    private int footerY;
    private final List<int[]> presetBoxes = new ArrayList<>();

    // Draw data, prepared by prepare() at the end of every init(); the draw only reads it.
    private final MenuButton[] gridButton = new MenuButton[MenuButtons.MENU_SLOTS];
    private final String[] gridIcon = new String[MenuButtons.MENU_SLOTS];
    private String[] rowIcon = new String[0];
    private final List<List<Component>> presetTips = new ArrayList<>();
    private Component titleText = Component.empty();
    private Component statusText = Component.empty();
    private int statusX;
    private Component listTitle = Component.empty();
    /** The grid cell whose tooltip {@link #tipLines} holds; -2 for none. */
    private int tipSlot = -2;
    private List<Component> tipLines = List.of();

    public MenuButtonsScreen(Screen parent) {
        super(Component.literal("SkyBlock Menu Buttons"));
        this.parent = parent;
    }

    private static SBSConfig.SkyBlockMenuButtonsSettings cfg() {
        return ConfigManager.getInstance().get().skyblockMenuButtons;
    }

    /** The list, never null. */
    static List<MenuButton> buttons() {
        SBSConfig.SkyBlockMenuButtonsSettings cfg = cfg();
        if (cfg.buttons == null) {
            cfg.buttons = new ArrayList<>();
        }
        return cfg.buttons;
    }

    /** Selects {@code button} (after an edit) and scrolls it into view on the next init. */
    void select(MenuButton button) {
        selected = button;
        int index = buttons().indexOf(button);
        if (index >= 0 && index < listScroll) {
            listScroll = index;
        } else if (index >= listScroll + visibleRows()) {
            listScroll = index - visibleRows() + 1;
        }
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        int margin = Math.min(SBSTheme.SCREEN_MARGIN, Math.max(2, Math.min(this.width, this.height) / 24));
        panelW = Math.min(Math.max(1, this.width - margin * 2), PANEL_MAX_W);
        panelH = Math.min(Math.max(1, this.height - margin * 2), PANEL_MAX_H);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        boolean compact = panelH < 220;
        pad = compact ? 6 : SBSTheme.PANEL_PADDING;
        header = compact ? this.font.lineHeight + 8 : SBSTheme.HEADER_HEIGHT;

        int contentX = panelX + pad;
        int contentW = panelW - pad * 2;
        int top = panelY + header + 4;
        footerY = panelY + panelH - pad - TOOL_H;
        int regionH = Math.max(1, footerY - 4 - top);

        // The map takes what fits beside a usable list; the list takes the rest.
        cell = Math.min(MAX_CELL, regionH / 6);
        cell = Math.min(cell, Math.max(MIN_CELL, (contentW - GAP - LIST_MIN_W) / MenuButtons.COLUMNS));
        cell = Math.max(MIN_CELL, cell);
        gridX = contentX;
        gridY = top + (regionH - cell * 6) / 2;
        listX = gridX + cell * MenuButtons.COLUMNS + GAP;
        listW = Math.max(1, contentX + contentW - listX);
        listY = top + this.font.lineHeight + 2;
        toolY = top + regionH - TOOL_H;
        listH = Math.max(ROW_H, toolY - 2 - listY);

        // A hand-edited config can hold a null entry; the editor is where it is tidied away.
        buttons().removeIf(java.util.Objects::isNull);
        if (selected != null && !buttons().contains(selected)) {
            selected = null;
        }

        addRenderableOnly(new Backdrop());
        addListRows();
        addToolbar();
        addFooter();
        prepare();
    }

    private int visibleRows() {
        return Math.max(1, listH / ROW_H);
    }

    private void addListRows() {
        List<MenuButton> all = buttons();
        int rows = visibleRows();
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, all.size() - rows)));
        int rowW = listW - SciFiScrollbar.WIDTH - 2;
        int switchW = this.font.width("OFF") + 10;
        for (int i = listScroll; i < all.size() && i < listScroll + rows; i++) {
            MenuButton button = all.get(i);
            int y = listY + (i - listScroll) * ROW_H;
            int labelW = rowW - ROW_H - switchW - 2;
            String text = rowText(button, labelW - 6);
            SciFiButton row = new SciFiButton(listX + ROW_H, y, labelW, ROW_H - 2,
                    Component.literal(text), () -> {
                        if (selected == button) {
                            edit(button);
                        } else {
                            selected = button;
                            confirmDelete = false;
                            status = "";
                            rebuildWidgets();
                        }
                    });
            addRenderableWidget(row);
            // The state and the way to change it are one control: a word that said "off" with its
            // switch elsewhere, under another name, was read as "cannot be switched on".
            SciFiButton onOff = new SciFiButton(listX + rowW - switchW, y, switchW, ROW_H - 2,
                    Component.literal(button.enabled ? "ON" : "OFF"), () -> {
                        button.enabled = !button.enabled;
                        selected = button;
                        changed(MenuButtons.displayLabel(button)
                                + (button.enabled ? " is on" : " is off - kept in the list"));
                    });
            onOff.setTooltip(Tooltip.create(Component.literal(button.enabled
                    ? "Shown in the SkyBlock Menu. Click to switch it off."
                    : "Not shown in the SkyBlock Menu. Click to switch it on.")));
            addRenderableWidget(onOff);
        }
    }

    /** A list row's caption: label and slot. Whether it is on stands on the switch beside it. */
    private String rowText(MenuButton button, int maxWidth) {
        String suffix = "  #" + button.slot
                + (MenuButtons.sanitiseCommand(button.command()).isEmpty() ? " (no command)" : "");
        String label = (button == selected ? "> " : "") + MenuButtons.displayLabel(button);
        int room = maxWidth - this.font.width(suffix);
        return room > 20 ? RowText.fit(this.font, label, room) + suffix : RowText.fit(this.font, label, maxWidth);
    }

    private void addToolbar() {
        if (selected == null) {
            return;
        }
        String[] labels = {"Edit", "▲", "▼",
                confirmDelete ? "Sure?" : "Delete"};
        Runnable[] actions = {
                () -> edit(selected),
                () -> move(-1),
                () -> move(1),
                this::delete};
        int x = listX;
        int available = listW;
        int total = 0;
        int[] widths = new int[labels.length];
        for (int i = 0; i < labels.length; i++) {
            widths[i] = this.font.width(labels[i]) + 8;
            total += widths[i] + 2;
        }
        // Spread spare room evenly; squeeze evenly when short. Never wider than the list column.
        int extra = (available - total) / labels.length;
        for (int i = 0; i < labels.length; i++) {
            int w = Math.max(10, widths[i] + extra);
            addRenderableWidget(new SciFiButton(x, toolY, w, TOOL_H, Component.literal(labels[i]), actions[i]));
            x += w + 2;
        }
    }

    private void addFooter() {
        presetBoxes.clear();
        int x = gridX;
        int size = TOOL_H + 2;
        for (MenuButtons.Preset preset : MenuButtons.PRESETS) {
            addRenderableWidget(new SciFiButton(x, footerY - 1, size, size, Component.empty(),
                    () -> addPreset(preset)));
            presetBoxes.add(new int[] {x, footerY - 1, size});
            x += size + 2;
        }
        int right = panelX + panelW - pad;
        int doneW = this.font.width("Done") + 12;
        int newW = this.font.width("+ New") + 12;
        addRenderableWidget(new SciFiButton(right - doneW, footerY, doneW, TOOL_H,
                Component.literal("Done"), this::onClose));
        if (right - doneW - 4 - newW >= x + 2) {
            addRenderableWidget(new SciFiButton(right - doneW - 4 - newW, footerY, newW, TOOL_H,
                    Component.literal("+ New"), () -> create(-1)));
        }
    }

    // ------------------------------------------------------------------ actions

    private void changed(String message) {
        status = message;
        confirmDelete = false;
        ConfigManager.getInstance().save();
        rebuildWidgets();
    }

    private void move(int delta) {
        List<MenuButton> all = buttons();
        int from = all.indexOf(selected);
        int to = from + delta;
        if (from < 0 || to < 0 || to >= all.size()) {
            return;
        }
        all.remove(from);
        all.add(to, selected);
        if (to < listScroll) {
            listScroll = to;
        } else if (to >= listScroll + visibleRows()) {
            listScroll = to - visibleRows() + 1;
        }
        changed("Moved");
    }

    private void delete() {
        if (selected == null) {
            return;
        }
        if (!confirmDelete) {
            confirmDelete = true;
            status = "Click Sure? to delete " + MenuButtons.displayLabel(selected);
            rebuildWidgets();
            return;
        }
        buttons().remove(selected);
        String name = MenuButtons.displayLabel(selected);
        selected = null;
        changed("Deleted " + name);
    }

    private void addPreset(MenuButtons.Preset preset) {
        List<MenuButton> all = buttons();
        MenuButton existing = MenuButtons.reuse(all, preset);
        if (existing != null) {
            select(existing);
            changed(preset.label() + " is in the list and on");
            return;
        }
        int preferred = preset.builtin().equals(MenuButton.BUILTIN_CHOCOLATE)
                ? MenuButtons.CHOCOLATE_DEFAULT_SLOT : -1;
        int slot = MenuButtons.firstFreeSlot(all, preferred);
        if (slot < 0) {
            changed("Every free slot already has a button");
            return;
        }
        MenuButton button = preset.create(slot);
        all.add(button);
        selected = button;
        listScroll = Math.max(listScroll, all.size() - visibleRows());
        changed("Added " + preset.label() + " on slot " + slot);
    }

    /** Opens the form for a new button on {@code slot}, or on the first free one when -1. */
    private void create(int slot) {
        int target = slot >= 0 ? slot : MenuButtons.firstFreeSlot(buttons(), -1);
        if (target < 0) {
            changed("Every free slot already has a button");
            return;
        }
        MenuButton draft = new MenuButton(target, "", "", "");
        Minecraft.getInstance().setScreenAndShow(new MenuButtonEditScreen(this, null, draft));
    }

    private void edit(MenuButton button) {
        Minecraft.getInstance().setScreenAndShow(new MenuButtonEditScreen(this, button, button.copy()));
    }

    @Override
    public void onClose() {
        ConfigManager.getInstance().save();
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ input

    /** The map slot under a screen point, or -1. */
    private int slotAt(double mouseX, double mouseY) {
        if (mouseX < gridX || mouseY < gridY || mouseX >= gridX + cell * MenuButtons.COLUMNS
                || mouseY >= gridY + cell * 6) {
            return -1;
        }
        return (int) ((mouseY - gridY) / cell) * MenuButtons.COLUMNS + (int) ((mouseX - gridX) / cell);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (scrollbar.handleClick(event.x(), event.y(), listScroll, this::scrollTo)) {
            return true;
        }
        if (super.mouseClicked(event, doubled)) {
            return true;
        }
        int slot = slotAt(event.x(), event.y());
        if (slot < 0 || Keys.button(event) != 0 || !MenuButtons.isFreeSlot(slot)) {
            return slot >= 0;
        }
        MenuButton there = MenuButtons.at(buttons(), slot, null);
        if (there == null) {
            create(slot);
        } else {
            // Decided on release: the same press starts a click and a drag.
            pressed = there;
            pressedSlot = slot;
            pressedIcon = MenuButtons.normaliseIcon(there.icon());
        }
        return true;
    }

    /** A click on a button of the map: select it, or edit it when it already is. */
    private void click(MenuButton there) {
        if (there == selected) {
            edit(there);
            return;
        }
        select(there);
        int index = buttons().indexOf(there);
        if (index >= listScroll + visibleRows()) {
            listScroll = index - visibleRows() + 1;
        }
        confirmDelete = false;
        status = "";
        rebuildWidgets();
    }

    /** Drops {@code button} on {@code slot}; a button already there takes the old slot. */
    private void drop(MenuButton button, int slot) {
        if (slot < 0) {
            return; // let go outside the map: nothing moves
        }
        String problem = MenuButtons.drop(buttons(), button, slot);
        selected = button;
        changed(problem == null ? "Moved to slot " + slot : problem);
    }

    private void scrollTo(int value) {
        if (value != listScroll) {
            listScroll = value;
            rebuildWidgets();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0 && mouseX >= listX) {
            scrollTo(Math.max(0, Math.min(listScroll - (int) Math.signum(scrollY), scrollbar.maxScroll())));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (pressed != null) {
            return true;
        }
        return scrollbar.handleDrag(event.y(), this::scrollTo) || super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (pressed != null) {
            MenuButton button = pressed;
            pressed = null;
            int slot = slotAt(event.x(), event.y());
            if (slot == pressedSlot) {
                click(button);
            } else {
                drop(button, slot);
            }
            return true;
        }
        return scrollbar.release() || super.mouseReleased(event);
    }

    // ------------------------------------------------------------------ drawing

    /** Draws {@code stack} filling a {@code size}-pixel box, scaled down when the box is under 16. */
    static void drawItem(GuiGraphicsExtractor g, ItemStack stack, int x, int y, int size) {
        if (size >= 16) {
            g.item(stack, x + (size - 16) / 2, y + (size - 16) / 2);
            return;
        }
        float scale = size / 16f;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.item(stack, 0, 0);
        g.pose().popMatrix();
    }

    static ItemStack icon(String key) {
        return SkyBlockItemIcons.getInstance().iconShared(key, null, 1);
    }

    /** Everything the draw needs, prepared once per {@link #init} - the draw only draws. */
    private void prepare() {
        List<MenuButton> all = buttons();
        for (int slot = 0; slot < MenuButtons.MENU_SLOTS; slot++) {
            MenuButton there = MenuButtons.isFreeSlot(slot) ? MenuButtons.at(all, slot, null) : null;
            gridButton[slot] = there;
            gridIcon[slot] = there == null ? null : MenuButtons.normaliseIcon(there.icon());
        }
        int rows = visibleRows();
        rowIcon = new String[Math.max(0, Math.min(rows, all.size() - listScroll))];
        for (int i = 0; i < rowIcon.length; i++) {
            rowIcon[i] = MenuButtons.normaliseIcon(all.get(listScroll + i).icon());
        }
        presetTips.clear();
        for (MenuButtons.Preset preset : MenuButtons.PRESETS) {
            presetTips.add(List.of(Component.literal("§fAdd " + preset.label()),
                    Component.literal("§7/" + preset.command()),
                    Component.literal("§8Lands on a free slot; edit it afterwards")));
        }
        String title = "SkyBlock Menu Buttons";
        titleText = Component.literal(RowText.fit(this.font, title, panelW - pad * 2));
        int statusRoom = panelW - pad * 3 - this.font.width(title);
        String shown = status.isEmpty() || statusRoom <= 30 ? "" : RowText.fit(this.font, status, statusRoom);
        statusText = Component.literal(shown);
        statusX = panelX + panelW - pad - this.font.width(shown);
        listTitle = Component.literal(RowText.fit(this.font,
                all.isEmpty() ? "No buttons yet - click an empty cell" : "Your buttons", listW));
        tipSlot = -2;
    }

    /** The grid tooltip for {@code slot}, rebuilt only when the hovered cell changes. */
    private List<Component> gridTip(int slot) {
        if (slot == tipSlot) {
            return tipLines;
        }
        tipSlot = slot;
        List<Component> tip = new ArrayList<>(4);
        String hypixel = MenuButtons.HYPIXEL_BUTTONS.get(slot);
        MenuButton there = gridButton[slot];
        if (hypixel != null) {
            tip.add(Component.literal("§7Hypixel: §f" + hypixel));
            tip.add(Component.literal("§8Not free - Hypixel's own button"));
        } else if (there != null) {
            tip.add(Component.literal("§f" + MenuButtons.displayLabel(there)
                    + (there.enabled ? "" : " §7(off - switch it on in the list)")));
            String command = MenuButtons.sanitiseCommand(there.command());
            tip.add(Component.literal(command.isEmpty() ? "§7No command - not drawn" : "§7/" + command));
            tip.add(Component.literal(there == selected ? "§eClick to edit" : "§eClick to select"));
            tip.add(Component.literal("§eDrag to another slot to move"));
        } else {
            tip.add(Component.literal("§f" + MenuButtons.slotLabel(slot)));
            tip.add(Component.literal("§eClick to add a button here"));
        }
        tipLines = tip;
        return tip;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        super.extractRenderState(g);
        // Drawn over the widgets: the icons on the list rows and on the preset buttons.
        for (int i = 0; i < rowIcon.length; i++) {
            drawItem(g, icon(rowIcon[i]), listX, listY + i * ROW_H, ROW_H - 2);
        }
        for (int i = 0; i < presetBoxes.size(); i++) {
            int[] box = presetBoxes.get(i);
            drawItem(g, icon(MenuButtons.PRESETS.get(i).icon()), box[0] + 1, box[1] + 1, box[2] - 2);
            if (mouseX >= box[0] && mouseX < box[0] + box[2] && mouseY >= box[1] && mouseY < box[1] + box[2]) {
                g.setTooltipForNextFrame(this.font, presetTips.get(i), Optional.empty(), mouseX, mouseY,
                        SBSTheme.tooltipStyle());
            }
        }
        int slot = slotAt(mouseX, mouseY);
        if (pressed != null) {
            if (slot != pressedSlot) {
                drawItem(g, icon(pressedIcon), mouseX - cell / 2, mouseY - cell / 2, cell - 1);
            }
        } else if (slot >= 0) {
            g.setTooltipForNextFrame(this.font, gridTip(slot), Optional.empty(), mouseX, mouseY,
                    SBSTheme.tooltipStyle());
        }
    }

    /** Panel, map, list frame and status - everything that sits under the widgets. */
    private final class Backdrop implements Renderable {

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            int mouseX = g.mouseX();
            int mouseY = g.mouseY();
            var font = MenuButtonsScreen.this.font;
            g.fill(0, 0, MenuButtonsScreen.this.width, MenuButtonsScreen.this.height, SBSTheme.BG_TINT);
            SciFiRender.glow(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER, SBSTheme.PANEL_GLOW, 2);
            SciFiRender.roundedRect(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER,
                    SBSTheme.PANEL_BORDER);
            SciFiRender.roundedRectGradient(g, panelX + 1, panelY + 1, panelW - 2, panelH - 2,
                    SBSTheme.PANEL_CORNER - 1, SBSTheme.PANEL_FILL_TOP, SBSTheme.PANEL_FILL_BOTTOM);

            // Header: title left, the last action's result right; the status yields.
            int titleY = panelY + (header - font.lineHeight) / 2;
            g.text(font, titleText, panelX + pad, titleY, SBSTheme.ACCENT_BRIGHT);
            g.text(font, statusText, statusX, titleY, SBSTheme.TEXT_MUTED);
            g.fill(panelX + pad, panelY + header, panelX + panelW - pad, panelY + header + 1, SBSTheme.ACCENT);

            drawGrid(g, mouseX, mouseY);

            g.text(font, listTitle, listX, listY - font.lineHeight - 2, SBSTheme.TEXT_MUTED);
            int rows = visibleRows();
            scrollbar.set(listX + listW - SciFiScrollbar.WIDTH, listY, rows * ROW_H, buttons().size(), rows);
            scrollbar.render(g, listScroll, mouseX, mouseY);
        }

        private void drawGrid(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            int hoveredSlot = slotAt(mouseX, mouseY);
            for (int slot = 0; slot < MenuButtons.MENU_SLOTS; slot++) {
                int x = gridX + (slot % MenuButtons.COLUMNS) * cell;
                int y = gridY + (slot / MenuButtons.COLUMNS) * cell;
                boolean hypixel = !MenuButtons.isFreeSlot(slot);
                MenuButton there = gridButton[slot];
                boolean over = slot == hoveredSlot && !hypixel;
                int fill = hypixel ? SBSTheme.CARD_BG_DISABLED : over ? SBSTheme.CARD_BG_HOVER : SBSTheme.CARD_BG;
                int border = there != null && there == selected ? SBSTheme.ACCENT_BRIGHT
                        : over ? SBSTheme.ACCENT : SBSTheme.CARD_BORDER;
                SciFiRender.roundedRectWithBorder(g, x, y, cell - 1, cell - 1, 2, fill, border);
                if (hypixel) {
                    // A small cross marks Hypixel's slots, so "not free" does not rest on the grey alone.
                    int m = cell / 2 - 1;
                    g.fill(x + m - 2, y + m, x + m + 3, y + m + 1, 0x60FFFFFF);
                    g.fill(x + m, y + m - 2, x + m + 1, y + m + 3, 0x60FFFFFF);
                } else if (there != null) {
                    drawItem(g, icon(gridIcon[slot]), x, y, cell - 1);
                    if (!there.enabled) {
                        g.fill(x, y, x + cell - 1, y + cell - 1, 0x90000000);
                    }
                }
            }
        }
    }
}
