/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import sbs.modid.client.ui.component.SciFiScrollbar;
import sbs.modid.client.ui.settings.SettingRowList;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** A scrolling grid of {@link WardrobeTile}s, three beside each other where they fit. It scrolls by whole rows. */
final class WardrobeGrid {

    /** @param description {@code null} for none */
    record Item(Enum<?> key, String label, String description) {}

    /** Asked for by the maintainer: large enough to see the thing, and a page is still seen at a glance. */
    private static final int COLUMNS = 3;
    /** Narrower than this a picture says nothing, so there are fewer columns instead. */
    private static final int MIN_TILE = 30;
    private static final int GAP = 4;
    /** Always kept free: whether the bar is needed would otherwise depend on the width it takes. */
    private static final int BAR_GUTTER = SciFiScrollbar.WIDTH + 3;

    private final SettingRowList.WidgetSink sink;
    private final Predicate<Enum<?>> worn;
    private final Consumer<Enum<?>> wear;
    private final List<WardrobeTile> tiles = new ArrayList<>();
    private final SciFiScrollbar bar = new SciFiScrollbar();

    private List<Item> items = List.of();
    private int x;
    private int top;
    private int width;
    private int bottom;
    private int scroll;

    private int columns = 1;
    private int visibleRows = 1;
    private int tileW;
    private int tileH;

    WardrobeGrid(SettingRowList.WidgetSink sink, Predicate<Enum<?>> worn, Consumer<Enum<?>> wear) {
        this.sink = sink;
        this.worn = worn;
        this.wear = wear;
    }

    /** Call before {@link #show}. */
    void setBounds(int x, int top, int width, int bottom) {
        this.x = x;
        this.top = top;
        this.width = width;
        this.bottom = bottom;
    }

    /** Fills the grid and scrolls to {@code first}, which may be {@code null}. */
    void show(List<Item> items, Enum<?> first) {
        this.items = items;
        measure();
        scroll = 0;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).key == first && i / columns >= visibleRows) {
                scroll = i / columns;
            }
        }
        rebuild();
    }

    /** Takes the tiles off the screen. */
    void clear() {
        items = List.of();
        rebuild();
    }

    private void measure() {
        int room = Math.max(1, width - BAR_GUTTER);
        columns = Math.clamp((room + GAP) / (MIN_TILE + GAP), 1, COLUMNS);
        tileW = Math.max(1, (room + GAP) / columns - GAP);
        tileH = tileW + WardrobeTile.nameHeight();
        int height = Math.max(1, bottom - top);
        if (rows() * (tileH + GAP) - GAP <= height) {
            visibleRows = Math.max(1, rows());
            return;
        }
        // A little lower or higher than they would like to be, so that whole rows fill the height.
        visibleRows = Math.max(1, Math.round((height + GAP) / (float) (tileH + GAP)));
        tileH = Math.max(1, (height + GAP) / visibleRows - GAP);
    }

    private int rows() {
        return (items.size() + columns - 1) / columns;
    }

    private void rebuild() {
        for (WardrobeTile tile : tiles) {
            sink.remove(tile);
        }
        tiles.clear();
        scroll = Math.clamp(scroll, 0, Math.max(0, rows() - visibleRows));
        int end = Math.min(items.size(), (scroll + visibleRows) * columns);
        for (int i = scroll * columns; i < end; i++) {
            Item item = items.get(i);
            WardrobeTile tile = new WardrobeTile(x + i % columns * (tileW + GAP),
                    top + (i / columns - scroll) * (tileH + GAP), tileW, tileH, item.key, item.label, item.description,
                    () -> worn.test(item.key), () -> wear.accept(item.key));
            sink.add(tile);
            tiles.add(tile);
        }
    }

    private void scrollTo(int row) {
        int wanted = Math.clamp(row, 0, Math.max(0, rows() - visibleRows));
        if (wanted != scroll) {
            scroll = wanted;
            rebuild();
        }
    }

    private void syncBar() {
        bar.set(x + width - SciFiScrollbar.WIDTH, top, bottom - top, rows(), visibleRows);
    }

    /** From the screen's own pass, after its widgets. */
    void renderScrollbar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        syncBar();
        bar.render(g, scroll, mouseX, mouseY);
    }

    /** Each of these returns whether the event was the grid's; ask before the tiles get it. */
    boolean mouseClicked(double mouseX, double mouseY) {
        syncBar();
        return bar.handleClick(mouseX, mouseY, scroll, this::scrollTo);
    }

    boolean mouseDragged(double mouseY) {
        syncBar();
        return bar.handleDrag(mouseY, this::scrollTo);
    }

    boolean mouseReleased() {
        return bar.release();
    }

    /** Page up and down, because Tab only reaches the tiles that are on the screen. */
    boolean keyPressed(int key) {
        if (items.isEmpty() || key != InputConstants.KEY_PAGEUP && key != InputConstants.KEY_PAGEDOWN) {
            return false;
        }
        scrollTo(scroll + (key == InputConstants.KEY_PAGEDOWN ? visibleRows : -visibleRows));
        return true;
    }

    boolean mouseScrolled(double mouseX, double mouseY, double steps) {
        if (steps == 0 || items.isEmpty() || mouseX < x || mouseX >= x + width || mouseY < top || mouseY >= bottom) {
            return false;
        }
        scrollTo(scroll - (int) Math.signum(steps));
        return true;
    }
}
