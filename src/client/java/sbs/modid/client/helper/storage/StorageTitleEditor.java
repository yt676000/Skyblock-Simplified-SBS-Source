/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.storage;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import sbs.modid.client.core.keybind.Keys;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.List;

/**
 * Renaming a storage page in place, on the title row of its card: right-click the title, type, Enter.
 * Escape drops the edit, a click anywhere else keeps it, and an empty name brings the default back.
 *
 * <p>{@link StorageOverviewOverlay} owns the cards and forwards its input here. This class owns the
 * text being typed and the title rows that were drawn this frame. Render / client thread only.
 */
final class StorageTitleEditor {

    private static final int KEY_ESCAPE = 256;
    private static final int KEY_ENTER = 257;
    private static final int KEY_NUMPAD_ENTER = 335;
    private static final int KEY_BACKSPACE = 259;

    /** A title row on screen: where it can be clicked, and which page it names. */
    private record Title(int x, int y, int w, int h, String id, String defaultLabel) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Title> titles = new ArrayList<>();
    private String editingId;
    private String defaultLabel = "";
    private String text = "";

    /** Start of a frame: the title rows are registered again as they are drawn. */
    void beginFrame() {
        titles.clear();
    }

    /** Registers a drawn title row, cut to the visible band {@code top..bottom}. */
    void title(int x, int y, int w, int h, int top, int bottom, String id, String defaultLabel) {
        int from = Math.max(y, top);
        int to = Math.min(y + h, bottom);
        if (to > from) {
            titles.add(new Title(x, from, w, to - from, id, defaultLabel));
        }
    }

    boolean typing() {
        return editingId != null;
    }

    boolean editing(String id) {
        return id.equals(editingId);
    }

    void cancel() {
        editingId = null;
        text = "";
    }

    /** Saves the typed name and ends the edit. */
    private void commit() {
        StorageNames.getInstance().rename(editingId, text, defaultLabel);
        cancel();
    }

    /**
     * Offers a click. A right-click on a title starts an edit; any other click first keeps the edit
     * that is open and then does what it always did.
     *
     * @return whether the click is used up
     */
    boolean click(double mx, double my, int button) {
        Title hit = null;
        for (Title title : titles) {
            if (title.contains(mx, my)) {
                hit = title;
                break;
            }
        }
        if (typing()) {
            if (hit != null && editing(hit.id())) {
                return true;   // a click into the field is not a click on the card
            }
            commit();
        }
        if (button != 1 || hit == null || !StorageNames.getInstance().canRename()) {
            return false;
        }
        editingId = hit.id();
        defaultLabel = hit.defaultLabel();
        text = StorageNames.getInstance().isNamed(editingId)
                ? StorageNames.getInstance().label(editingId, "") : "";
        return true;
    }

    /** Every key belongs to the field while it is open, so an inventory key cannot close the menu. */
    boolean key(KeyEvent event) {
        if (!typing()) {
            return false;
        }
        int key = Keys.code(event);
        if (key == KEY_ESCAPE) {
            cancel();
        } else if (key == KEY_ENTER || key == KEY_NUMPAD_ENTER) {
            commit();
        } else if (key == KEY_BACKSPACE && !text.isEmpty()) {
            text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
        }
        return true;
    }

    boolean charTyped(CharacterEvent event) {
        if (!typing()) {
            return false;
        }
        String typed = event.codepointAsString();
        if (event.isAllowedChatCharacter() && text.length() + typed.length() <= StorageNameBook.MAX_LENGTH) {
            text += typed;
        }
        return true;
    }

    /** The open field, over the title row at {@code x, y}. The end of a long name stays in view. */
    void draw(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, SBSTheme.SEARCH_FILL | 0xFF000000);
        g.fill(x, y + h - 1, x + w, y + h, SBSTheme.ACCENT_BRIGHT);
        int room = w - 6;
        String shown = font.width(text) <= room ? text : font.plainSubstrByWidth(text, room, true);
        g.text(font, Component.literal(text.isEmpty() ? "§8" + defaultLabel : shown), x + 2, y + 2, SBSTheme.TEXT);
        if ((System.currentTimeMillis() / 500) % 2 == 0) {
            int caret = x + 2 + font.width(shown);
            g.fill(caret, y + 1, caret + 1, y + h - 2, SBSTheme.ACCENT_BRIGHT);
        }
    }

    /** What hovering a title says: the default label once renamed, and how to change the name. */
    List<Component> tooltip(String id, String label, String defaultLabel) {
        if (!StorageNames.getInstance().canRename()) {
            return null;
        }
        List<Component> tip = new ArrayList<>(3);
        tip.add(Component.literal("§f" + label));
        if (StorageNames.getInstance().isNamed(id)) {
            tip.add(Component.literal("§7" + defaultLabel));
            tip.add(Component.literal("§8Right-click to rename, empty name to reset"));
        } else {
            tip.add(Component.literal("§8Right-click to rename"));
        }
        return tip;
    }
}
