/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.skyblockmenu.model;

import java.util.ArrayList;
import java.util.List;

/**
 * One shortcut button on a free slot of Hypixel's {@code SkyBlock Menu}.
 *
 * <p>A plain mutable POJO because Gson reads it straight out of the config, like
 * {@code CommandShortcut} and {@code InventoryButton}. Every field is read through an accessor that
 * tolerates {@code null}: a hand-edited or half-written config can hold anything, and a button that
 * cannot be read is simply not drawn.
 *
 * <p>Stored values are what the player typed. They are sanitised where they are used
 * ({@link sbs.modid.client.helper.skyblockmenu.logic.MenuButtons#sanitiseCommand}), never rewritten
 * on load, so a command the rules reject stays visible in the editor with the reason beside it
 * instead of disappearing.
 */
public final class MenuButton {

    /** Value of {@link #builtin} for the Chocolate Factory button, whose tooltip is live. */
    public static final String BUILTIN_CHOCOLATE = "chocolate_factory";

    /** Menu slot, 0-53. Only filler slots are legal; see {@code MenuButtons.slotProblem}. */
    public int slot = -1;

    /** SkyBlock item id ({@code ENCHANTED_DIAMOND}) or a vanilla item name ({@code COCOA_BEANS}). */
    public String icon = "";

    /** Shown as the tooltip's first line. */
    public String label = "";

    /** The command a click sends, without the leading slash. */
    public String command = "";

    /** Extra tooltip lines under the label. */
    public List<String> tooltip = new ArrayList<>();

    /** Off keeps the button configured but not drawn. */
    public boolean enabled = true;

    /**
     * Empty for a button the player made; {@link #BUILTIN_CHOCOLATE} for the one that replaced the
     * Chocolate Factory shortcut and keeps its live tooltip. Player state - never renamed.
     */
    public String builtin = "";

    /** Gson needs a no-arg constructor. */
    public MenuButton() {
    }

    public MenuButton(int slot, String icon, String label, String command) {
        this.slot = slot;
        this.icon = icon;
        this.label = label;
        this.command = command;
    }

    public String icon() {
        return icon == null ? "" : icon;
    }

    public String label() {
        return label == null ? "" : label;
    }

    public String command() {
        return command == null ? "" : command;
    }

    /** Never null; null entries are skipped by the readers. */
    public List<String> tooltip() {
        if (tooltip == null) {
            tooltip = new ArrayList<>();
        }
        return tooltip;
    }

    public boolean isChocolate() {
        return BUILTIN_CHOCOLATE.equals(builtin);
    }

    /** A deep copy, so the editor can work on a draft and discard it on Cancel. */
    public MenuButton copy() {
        MenuButton copy = new MenuButton(slot, icon(), label(), command());
        copy.tooltip = new ArrayList<>(tooltip());
        copy.enabled = enabled;
        copy.builtin = builtin == null ? "" : builtin;
        return copy;
    }

    /** Copies every field of {@code from} into this button (Save in the editor). */
    public void setFrom(MenuButton from) {
        slot = from.slot;
        icon = from.icon();
        label = from.label();
        command = from.command();
        tooltip = new ArrayList<>(from.tooltip());
        enabled = from.enabled;
        builtin = from.builtin == null ? "" : from.builtin;
    }
}
