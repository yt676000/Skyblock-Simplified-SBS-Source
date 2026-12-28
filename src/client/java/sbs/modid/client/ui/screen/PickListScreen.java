/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.ui.screen;

import sbs.modid.client.core.keybind.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.component.SciFiButton;
import sbs.modid.client.ui.component.SciFiScrollbar;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A searchable tick list for any setting that is a set of names: search box on top (matches the name
 * and its group), scrollable rows with a checkbox, a count in the footer. What is listed and where
 * the ticks are stored comes from the {@link Source}; every change is written at once, so there is
 * no apply step.
 *
 * <p>A name that is not in the list can still be typed and added, and stays listed as "Custom".
 */
public class PickListScreen extends Screen {

    /**
     * One selectable name.
     *
     * @param name  what is shown and stored
     * @param group the muted text on the right; searchable too
     */
    public record Entry(String name, String group) {
    }

    /**
     * What a pick list offers and where its ticks live.
     *
     * @param title     the panel title
     * @param hint      the empty search box's text
     * @param entries   everything that can be ticked, in display order
     * @param selection the stored names, read each time it is needed
     * @param store     writes a changed selection and saves it
     * @param selectAll whether "Select All" is offered; not where the names end up in one text field
     */
    public record Source(String title, String hint, List<Entry> entries, Supplier<Set<String>> selection,
                         Consumer<Set<String>> store, boolean selectAll) {

        /** A source over a setting that is one comma-separated text field. */
        public static Source commaSeparated(String title, String hint, List<Entry> entries,
                                            Supplier<String> getter, Consumer<String> setter) {
            return new Source(title, hint, entries, () -> PickNames.split(getter.get()),
                    names -> setter.accept(String.join(", ", names)), false);
        }
    }

    /** The names in a comma-separated setting, as this screen reads them, for a row that sums them up. */
    public static List<String> names(String raw) {
        return List.copyOf(PickNames.split(raw));
    }

    private static final int ROW_H = 18;

    private final Source source;
    /** The entries' names as {@link PickNames#key} writes them. */
    private final Set<String> known = new HashSet<>();
    /** The current ticks, in stored order, and their keys - what the draw reads. */
    private final Set<String> selected = new LinkedHashSet<>();
    private final Set<String> selectedKeys = new HashSet<>();

    private final Screen parent;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int dividerY;
    private int innerX;
    private int contentW;
    private int listTop;
    private int listBottom;

    private EditBox search;
    private List<Entry> results = List.of();
    private int scroll;
    private int scrollMax;

    /** The list's scrollbar - the shared one, so it can actually be dragged. */
    private final SciFiScrollbar bar = new SciFiScrollbar();

    /** The synthetic "add the typed name" row, or null when not applicable. */
    private Entry addEntry;

    /**
     * @param parent the screen to return to on close (the settings screen), so the module page is
     *               restored exactly as the player left it.
     */
    public PickListScreen(Screen parent, Source source) {
        super(Component.literal(source.title()));
        this.parent = parent;
        this.source = source;
        for (Entry entry : source.entries()) {
            known.add(PickNames.key(entry.name()));
        }
        readSelection();
    }

    private void readSelection() {
        selected.clear();
        selectedKeys.clear();
        selected.addAll(source.selection().get());
        for (String name : selected) {
            selectedKeys.add(PickNames.key(name));
        }
    }

    private void write() {
        source.store().accept(new LinkedHashSet<>(selected));
        readSelection();
    }

    @Override
    protected void init() {
        panelW = clamp(this.width - SBSTheme.SCREEN_MARGIN * 2, 380, 560);
        panelH = clamp(this.height - SBSTheme.SCREEN_MARGIN * 2, 260, 460);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        dividerY = panelY + SBSTheme.HEADER_HEIGHT;
        int pad = SBSTheme.PANEL_PADDING;
        innerX = panelX + pad;
        contentW = panelW - pad * 2;

        int topY = dividerY + SBSTheme.GAP_AFTER_HEADER;
        int btnW = 70;
        int textH = this.font.lineHeight;

        listTop = topY + SBSTheme.SEARCH_HEIGHT + 6;
        listBottom = panelY + panelH - pad - font.lineHeight - 4;

        // The panel (background, search-field chrome, the list) renders FIRST, so the widgets added
        // after it paint ON TOP - otherwise the 94%-opaque search-field fill covers the EditBox text
        // and typing looks like it does nothing (the query still updates, so search worked blind).
        addRenderableOnly(new PanelRenderable());

        search = new EditBox(this.font, innerX + 6, topY + (SBSTheme.SEARCH_HEIGHT - textH) / 2,
                contentW - btnW * 2 - 24, textH, Component.literal("Search"));
        search.setBordered(false);
        search.setMaxLength(48);
        search.setTextColor(SBSTheme.TEXT);
        search.setHint(Component.literal(source.hint()));
        search.setResponder(query -> refresh());
        addRenderableWidget(search);
        setInitialFocus(search);

        // Bulk actions: tick everything currently shown by the filter, or clear the whole selection.
        if (source.selectAll()) {
            addRenderableWidget(new SciFiButton(innerX + contentW - btnW * 2 - 6, topY, btnW,
                    SBSTheme.SEARCH_HEIGHT, Component.literal("Select All"), this::selectAllShown));
        }
        addRenderableWidget(new SciFiButton(innerX + contentW - btnW, topY, btnW,
                SBSTheme.SEARCH_HEIGHT, Component.literal("Clear"), this::clearAll));

        refresh();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    private void refresh() {
        String q = search == null ? "" : search.getValue().trim();
        String needle = q.toLowerCase(Locale.ROOT);
        List<Entry> list = new ArrayList<>();
        // Names the player added that the list does not know stay visible and removable.
        for (String name : selected) {
            if (!known.contains(PickNames.key(name)) && matches(name, needle)) {
                list.add(new Entry(name, "Custom"));
            }
        }
        for (Entry entry : source.entries()) {
            if (matches(entry.name(), needle) || matches(entry.group(), needle)) {
                list.add(entry);
            }
        }
        // Offer to add the typed text as it is: the list is what we know of, not all there is.
        addEntry = null;
        if (!q.isEmpty() && q.indexOf(',') < 0 && !known.contains(PickNames.key(q)) && !selectedKeys.contains(PickNames.key(q))) {
            addEntry = new Entry(q, "+ Add this name");
            list.add(0, addEntry);
        }
        results = list;
        scroll = 0;
    }

    private static boolean matches(String text, String needle) {
        return needle.isEmpty() || text.toLowerCase(Locale.ROOT).contains(needle);
    }

    private boolean isSelected(Entry entry) {
        return selectedKeys.contains(PickNames.key(entry.name()));
    }

    private void toggle(Entry entry) {
        if (entry == addEntry) {
            selected.add(entry.name());
            write();
            refresh();   // it becomes a normal "Custom" row now
            return;
        }
        String wanted = PickNames.key(entry.name());
        if (!selected.removeIf(name -> PickNames.key(name).equals(wanted))) {
            selected.add(entry.name());
        }
        write();
    }

    /** Ticks everything the current filter shows (leaving the rest of the selection untouched). */
    private void selectAllShown() {
        for (Entry entry : results) {
            if (!isSelected(entry)) {
                selected.add(entry.name());
            }
        }
        write();
        refresh();
    }

    private void clearAll() {
        selected.clear();
        write();
        refresh();
    }

    // ------------------------------------------------------------------
    // Input
    // ------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) {
            return true;
        }
        // The bar before the rows: a click on it must not also tick the entry behind it.
        if (bar.handleClick(event.x(), event.y(), scroll, value -> scroll = value)) {
            return true;
        }
        if (event.x() < innerX || event.x() > innerX + contentW
                || event.y() < listTop || event.y() >= listBottom) {
            return false;
        }
        int row = scroll + (int) ((event.y() - listTop) / ROW_H);
        if (row < 0 || row >= results.size()) {
            return false;
        }
        toggle(results.get(row));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            scroll = clamp(scroll - (int) Math.signum(scrollY), 0, scrollMax);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (bar.handleDrag(event.y(), value -> scroll = value)) {
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return bar.release() || super.mouseReleased(event);
    }

    /** Feeds the shared scrollbar the list's track box, from what the render pass measured. */
    private void syncBar(int total, int visible) {
        bar.set(innerX + contentW - SciFiScrollbar.WIDTH, listTop, visible * ROW_H, total, visible);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Escape closes back to the settings page even while the search box is focused.
        if (Keys.code(event) == 256) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private final class PanelRenderable implements Renderable {

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            int mouseX = g.mouseX();
            int mouseY = g.mouseY();
            var font = PickListScreen.this.font;
            g.fill(0, 0, PickListScreen.this.width, PickListScreen.this.height, SBSTheme.BG_TINT);
            SciFiRender.glow(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER, SBSTheme.PANEL_GLOW, 2);
            SciFiRender.roundedRect(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER, SBSTheme.PANEL_BORDER);
            SciFiRender.roundedRectGradient(g, panelX + 1, panelY + 1, panelW - 2, panelH - 2,
                    SBSTheme.PANEL_CORNER - 1, SBSTheme.PANEL_FILL_TOP, SBSTheme.PANEL_FILL_BOTTOM);

            int titleY = panelY + (SBSTheme.HEADER_HEIGHT - font.lineHeight) / 2;
            g.centeredText(font, Component.literal(source.title()), panelX + panelW / 2, titleY,
                    SBSTheme.ACCENT_BRIGHT);
            int pad = SBSTheme.PANEL_PADDING;
            g.fill(panelX + pad, dividerY, panelX + panelW - pad, dividerY + 1, SBSTheme.ACCENT);

            int topY = dividerY + SBSTheme.GAP_AFTER_HEADER;
            SciFiRender.roundedRectWithBorder(g, innerX, topY, contentW - 70 * 2 - 12, SBSTheme.SEARCH_HEIGHT,
                    SBSTheme.CORNER_RADIUS, SBSTheme.SEARCH_FILL,
                    search.isFocused() ? SBSTheme.ACCENT_BRIGHT : SBSTheme.CARD_BORDER);

            drawList(g, mouseX, mouseY);
            drawFooter(g);
        }

        private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            var font = PickListScreen.this.font;
            if (results.isEmpty()) {
                g.centeredText(font, Component.literal("§7Nothing matches."),
                        panelX + panelW / 2, listTop + 12, SBSTheme.TEXT_MUTED);
                scrollMax = 0;
                return;
            }
            int visible = Math.max(1, (listBottom - listTop) / ROW_H);
            scrollMax = Math.max(0, results.size() - visible);
            scroll = clamp(scroll, 0, scrollMax);

            boolean scrollable = results.size() > visible;
            int rowW = contentW - (scrollable ? SciFiScrollbar.WIDTH + 3 : 0);
            int y = listTop;
            for (int i = scroll; i < results.size() && i < scroll + visible; i++) {
                drawRow(g, results.get(i), innerX, y, rowW, mouseX, mouseY);
                y += ROW_H;
            }
            syncBar(results.size(), visible);
            bar.render(g, scroll, mouseX, mouseY);
        }

        /** One row: a checkbox, the name, and its muted group. */
        private void drawRow(GuiGraphicsExtractor g, Entry entry, int x, int y, int w,
                             int mouseX, int mouseY) {
            var font = PickListScreen.this.font;
            int h = ROW_H - 2;
            boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
            SciFiRender.roundedRectWithBorder(g, x, y, w, h, SBSTheme.CORNER_RADIUS,
                    hovered ? SBSTheme.CARD_BG_HOVER : SBSTheme.CARD_BG, SBSTheme.CARD_BORDER);

            int textY = y + (h - font.lineHeight) / 2;
            boolean isAdd = entry == addEntry;
            boolean ticked = isSelected(entry);

            // Checkbox: a green "+" for the add-row, a check when ticked, a hollow border otherwise.
            int boxSize = 9;
            int boxX = x + 4;
            int boxY = y + (h - boxSize) / 2;
            SciFiRender.roundedRectWithBorder(g, boxX, boxY, boxSize, boxSize, 2,
                    ticked ? SBSTheme.ACCENT : SBSTheme.CARD_BG,
                    isAdd || ticked ? SBSTheme.ACCENT_BRIGHT : SBSTheme.CARD_BORDER);
            if (isAdd) {
                g.text(font, Component.literal("§a+"), boxX + 1, boxY - 1, SBSTheme.TEXT);
            } else if (ticked) {
                g.text(font, Component.literal("§f✔"), boxX + 1, boxY - 1, SBSTheme.TEXT);
            }

            int nameX = boxX + boxSize + 5;
            g.text(font, Component.literal((isAdd ? "§a" : ticked ? "§f" : "§7") + entry.name()), nameX,
                    textY, SBSTheme.TEXT);

            String group = "§8" + entry.group();
            int groupW = font.width(group);
            if (nameX + font.width(entry.name()) + 8 + groupW < x + w - 4) {
                g.text(font, Component.literal(group), x + w - 4 - groupW, textY, SBSTheme.TEXT_MUTED);
            }
        }

        private void drawFooter(GuiGraphicsExtractor g) {
            var font = PickListScreen.this.font;
            int y = listBottom + 2;
            String status = "§7" + selected.size() + " selected §8· " + source.entries().size() + " listed";
            g.text(font, Component.literal(status), innerX, y, SBSTheme.TEXT_MUTED);
            String hint = "§8click a row to toggle · Esc to go back";
            g.text(font, Component.literal(hint), innerX + contentW - font.width(hint), y, SBSTheme.TEXT_MUTED);
        }
    }
}
