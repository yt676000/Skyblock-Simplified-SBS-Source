/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.skyblockmenu.logic;

import sbs.modid.client.helper.skyblockmenu.model.MenuButton;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The rules behind the shortcut buttons on Hypixel's {@code SkyBlock Menu}, on plain values so they
 * can be tested without a game: which slots a button may take, what a command must look like to be
 * sent, the presets, the one-time move of the old Chocolate Factory settings, and how often a click
 * may send anything.
 *
 * <p>Layout: {@code docs/skyblock-ui/menus.md}, <i>SkyBlock Menu</i>. Hypixel's own buttons are in
 * {@link #HYPIXEL_BUTTONS}; every other slot of the 54 is a filler pane in both captures. A button
 * only ever replaces a pane, never a real item - the decorator checks that per slot as well, because
 * a slot listed free here can still be taken by Hypixel tomorrow.
 */
public final class MenuButtons {

    /** The menu's title, colour-stripped, trimmed and lowercased as {@code MenuFrame} gives it. */
    public static final String TITLE = "skyblock menu";

    /** Slots in the 54-slot menu. */
    public static final int MENU_SLOTS = 54;

    /** Columns of the menu grid. */
    public static final int COLUMNS = 9;

    /**
     * Hypixel's buttons by slot, with the name each one carries. CONFIRMED by the 2026-09-28 and
     * 2026-10-04 captures (same 18 slots); the editor shows the names on the greyed cells.
     */
    public static final Map<Integer, String> HYPIXEL_BUTTONS = hypixelButtons();

    /** Longest command a button sends, without the slash. Longer is refused, never cut. */
    public static final int MAX_COMMAND_LENGTH = 100;

    /** Longest label. */
    public static final int MAX_LABEL_LENGTH = 32;

    /** Most extra tooltip lines, and the longest one. */
    public static final int MAX_TOOLTIP_LINES = 5;
    public static final int MAX_TOOLTIP_LINE_LENGTH = 60;

    /** What separates tooltip lines in the editor's single field. */
    public static final String TOOLTIP_SEPARATOR = "|";

    /** Drawn when a button names no icon or one that does not resolve to anything. */
    public static final String FALLBACK_ICON = "PAPER";

    /** Minimum time between two commands from any button, in milliseconds. */
    public static final long COOLDOWN_MS = 1_000L;

    /** The Chocolate Factory button's slot: right of Personal Bank (33). Default of the old setting. */
    public static final int CHOCOLATE_DEFAULT_SLOT = 34;

    /**
     * The command the Chocolate Factory button sends. UNVERIFIED in game which of this and the short
     * alias Hypixel prefers; the long form is the one the old shortcut shipped with. The decorator
     * logs the first menu that opens after a click, which is how this gets confirmed.
     */
    public static final String CHOCOLATE_COMMAND = "chocolatefactory";

    /**
     * Where a new button lands when no slot was picked: next to Hypixel's own block of buttons
     * first, then the rest in reading order. Purely a convenience - the player can move it.
     */
    private static final int[] PREFERRED_SLOTS = {
            34, 28, 37, 38, 39, 40, 41, 42, 43, 10, 11, 12, 14, 15, 16};

    /** One-click starting points in the editor. Every field stays editable after adding. */
    public static final List<Preset> PRESETS = List.of(
            new Preset("chocolate_factory", "Chocolate Factory", "COCOA_BEANS", CHOCOLATE_COMMAND,
                    MenuButton.BUILTIN_CHOCOLATE),
            new Preset("pets", "Pets", "BONE", "pets", ""),
            new Preset("bazaar", "Bazaar", "GOLD_INGOT", "bz", ""),
            new Preset("storage", "Storage", "CHEST", "storage", ""),
            new Preset("warp_garden", "Warp Garden", "SUNFLOWER", "warp garden", ""),
            new Preset("craft", "Craft", "CRAFTING_TABLE", "craft", ""));

    private MenuButtons() {
    }

    /**
     * A preset button.
     *
     * @param id      stable id, for nothing but telling presets apart
     * @param builtin {@link MenuButton#builtin} of the button it makes
     */
    public record Preset(String id, String label, String icon, String command, String builtin) {

        /** A new button from this preset on {@code slot}. */
        public MenuButton create(int slot) {
            MenuButton button = new MenuButton(slot, icon, label, command);
            button.builtin = builtin;
            return button;
        }
    }

    /**
     * The button {@code preset} already made, switched on again, or {@code null} when the preset has
     * to add a new one. Only a built-in preset exists once; the others may be added repeatedly.
     *
     * <p>Switched on, because that is what a click on a preset asks for. The Chocolate Factory button
     * can arrive switched off from the old setting, and its preset then answered "already in the
     * list" and left it off.
     */
    public static MenuButton reuse(List<MenuButton> all, Preset preset) {
        if (preset.builtin().isEmpty()) {
            return null;
        }
        for (MenuButton button : all) {
            if (button != null && preset.builtin().equals(button.builtin)) {
                button.enabled = true;
                return button;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ slots

    /** Whether {@code slot} is a filler slot of the menu, i.e. one a button may take at all. */
    public static boolean isFreeSlot(int slot) {
        return slot >= 0 && slot < MENU_SLOTS && !HYPIXEL_BUTTONS.containsKey(slot);
    }

    /** Every filler slot of the menu, ascending. */
    public static List<Integer> freeSlots() {
        List<Integer> slots = new ArrayList<>(MENU_SLOTS - HYPIXEL_BUTTONS.size());
        for (int slot = 0; slot < MENU_SLOTS; slot++) {
            if (isFreeSlot(slot)) {
                slots.add(slot);
            }
        }
        return slots;
    }

    /**
     * Why {@code button} may not sit on {@code slot}, or {@code null} when it may.
     *
     * @param all  every configured button; another one already on the slot blocks it
     * @param self the button being placed, which never blocks itself (may be null for a new one)
     */
    public static String slotProblem(int slot, List<MenuButton> all, MenuButton self) {
        if (slot < 0 || slot >= MENU_SLOTS) {
            return "Slot must be 0 to " + (MENU_SLOTS - 1);
        }
        String hypixel = HYPIXEL_BUTTONS.get(slot);
        if (hypixel != null) {
            return "Hypixel's " + hypixel + " is on slot " + slot;
        }
        MenuButton other = at(all, slot, self);
        if (other != null) {
            return "Slot " + slot + " already has " + displayLabel(other);
        }
        return null;
    }

    /** The button other than {@code except} on {@code slot}, or {@code null}. */
    public static MenuButton at(List<MenuButton> all, int slot, MenuButton except) {
        if (all == null) {
            return null;
        }
        for (MenuButton button : all) {
            if (button != null && button != except && button.slot == slot) {
                return button;
            }
        }
        return null;
    }

    /**
     * Moves {@code button} to {@code slot}. A button already there goes to the slot this one leaves,
     * so no two ever end up on one slot.
     *
     * @return why it cannot be moved there, or {@code null} when it was
     */
    public static String drop(List<MenuButton> all, MenuButton button, int slot) {
        if (!isFreeSlot(slot)) {
            return "That slot is Hypixel's own - not moved";
        }
        MenuButton there = at(all, slot, button);
        if (there != null) {
            there.slot = button.slot;
        }
        button.slot = slot;
        return null;
    }

    /** The first free slot no button holds, preferring {@code preferred}; {@code -1} when full. */
    public static int firstFreeSlot(List<MenuButton> all, int preferred) {
        if (isFreeSlot(preferred) && at(all, preferred, null) == null) {
            return preferred;
        }
        for (int slot : PREFERRED_SLOTS) {
            if (isFreeSlot(slot) && at(all, slot, null) == null) {
                return slot;
            }
        }
        for (int slot = 0; slot < MENU_SLOTS; slot++) {
            if (isFreeSlot(slot) && at(all, slot, null) == null) {
                return slot;
            }
        }
        return -1;
    }

    /** How a slot is named to the player: its number and its place in the grid, both from 1. */
    public static String slotLabel(int slot) {
        return "Slot " + slot + " (row " + (slot / COLUMNS + 1) + ", column " + (slot % COLUMNS + 1) + ")";
    }

    // ------------------------------------------------------------------ commands

    /**
     * The command exactly as it will be sent, without the slash, or {@code ""} when it must not be
     * sent at all ({@link #commandProblem} says why).
     *
     * <p>Only the edges are tidied - surrounding spaces and the leading slashes the player may have
     * typed. Nothing in the middle is changed: a command that is not the one the player wrote is
     * worse than one that is refused, so a command that breaks a rule is refused whole, never cut
     * down to something that passes.
     */
    public static String sanitiseCommand(String raw) {
        String body = strip(raw);
        return body.isEmpty() || problemOf(body) != null ? "" : body;
    }

    /** Why {@code raw} cannot be sent, or {@code null} when it can. */
    public static String commandProblem(String raw) {
        String body = strip(raw);
        return body.isEmpty() ? "No command" : problemOf(body);
    }

    private static String strip(String raw) {
        if (raw == null) {
            return "";
        }
        int start = 0;
        int end = raw.length();
        while (start < end && (Character.isWhitespace(raw.charAt(start)) || raw.charAt(start) == '/')) {
            start++;
        }
        while (end > start && Character.isWhitespace(raw.charAt(end - 1))) {
            end--;
        }
        return raw.substring(start, end);
    }

    /**
     * The single-command rules. A button sends one command per click, the way typing it would, so
     * anything that could read as a second one - a line break, a {@code ;} or {@code &&} chain, or a
     * {@code /} opening another command mid-line - is refused. The section sign is refused because
     * the server rejects chat containing it.
     */
    private static String problemOf(String body) {
        if (body.length() > MAX_COMMAND_LENGTH) {
            return "Longer than " + MAX_COMMAND_LENGTH + " characters";
        }
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return "Contains a line break or control character";
            }
            if (c == '§') {
                return "Contains a colour code sign";
            }
            if (c == ';') {
                return "One command only - no ;";
            }
            if (c == '&' && i + 1 < body.length() && body.charAt(i + 1) == '&') {
                return "One command only - no &&";
            }
            if (c == '/' && Character.isWhitespace(body.charAt(i - 1))) {
                return "One command only - no second /command";
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ text

    /** The label as drawn: trimmed and capped, or the command when the label is empty. */
    public static String displayLabel(MenuButton button) {
        String label = button.label().trim();
        if (label.isEmpty()) {
            String command = sanitiseCommand(button.command());
            return command.isEmpty() ? "Button" : "/" + command;
        }
        return label.length() > MAX_LABEL_LENGTH ? label.substring(0, MAX_LABEL_LENGTH) : label;
    }

    /** The editor's single tooltip field split into lines: trimmed, blank ones dropped, capped. */
    public static List<String> parseTooltip(String field) {
        if (field == null || field.isBlank()) {
            return new ArrayList<>();
        }
        List<String> lines = new ArrayList<>(MAX_TOOLTIP_LINES);
        int from = 0;
        while (from <= field.length() && lines.size() < MAX_TOOLTIP_LINES) {
            int bar = field.indexOf(TOOLTIP_SEPARATOR, from);
            String part = (bar < 0 ? field.substring(from) : field.substring(from, bar)).trim();
            if (!part.isEmpty()) {
                lines.add(part.length() > MAX_TOOLTIP_LINE_LENGTH
                        ? part.substring(0, MAX_TOOLTIP_LINE_LENGTH) : part);
            }
            if (bar < 0) {
                break;
            }
            from = bar + TOOLTIP_SEPARATOR.length();
        }
        return lines;
    }

    /** The inverse of {@link #parseTooltip}, for filling the editor field. */
    public static String joinTooltip(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            if (line == null || line.isBlank()) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ').append(TOOLTIP_SEPARATOR).append(' ');
            }
            out.append(line.trim());
        }
        return out.toString();
    }

    /**
     * An icon id as the icon registry looks it up: trimmed, upper-case, spaces as underscores and
     * without a {@code minecraft:} prefix, so {@code minecraft:cocoa_beans} and {@code Cocoa Beans}
     * both name the vanilla item. {@link #FALLBACK_ICON} when empty.
     */
    public static String normaliseIcon(String raw) {
        if (raw == null || raw.isBlank()) {
            return FALLBACK_ICON;
        }
        String id = raw.trim();
        if (id.regionMatches(true, 0, "minecraft:", 0, 10)) {
            id = id.substring(10);
        }
        return id.replace(' ', '_').toUpperCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ drawing

    /**
     * Whether a button is drawn and takes clicks.
     *
     * @param button          the configured button
     * @param featureOn       the module's switch
     * @param normalisedTitle the open menu's title as {@code MenuFrame.normalised()} gives it
     * @param slotIsFiller    whether the button's slot holds a filler pane right now
     */
    public static boolean shows(MenuButton button, boolean featureOn, String normalisedTitle,
                                boolean slotIsFiller) {
        return featureOn && button != null && button.enabled && TITLE.equals(normalisedTitle)
                && isFreeSlot(button.slot) && slotIsFiller && !sanitiseCommand(button.command()).isEmpty();
    }

    // ------------------------------------------------------------------ migration

    /**
     * The default list: the Chocolate Factory button where the old shortcut sat by default. A new
     * config starts with it because the old shortcut was on by default.
     */
    public static List<MenuButton> defaults() {
        List<MenuButton> buttons = new ArrayList<>(1);
        buttons.add(PRESETS.get(0).create(CHOCOLATE_DEFAULT_SLOT));
        return buttons;
    }

    /**
     * Carries the old Chocolate Factory settings ({@code chocolateFactory.menuShortcut} and
     * {@code menuShortcutSlot}) into the built-in button, once per config.
     *
     * <p>Only values the player changed are carried: the old fields stay in the file for a release
     * and keep their defaults in any config created since, so copying them wholesale would switch a
     * button back on that the player had turned off after a reset. A slot that is not a free slot, or
     * that another button already holds, is ignored the way the old setting ignored it.
     *
     * @return whether anything changed
     */
    public static boolean migrateChocolate(List<MenuButton> buttons, boolean oldEnabled, int oldSlot) {
        if (buttons == null) {
            return false;
        }
        MenuButton chocolate = null;
        for (MenuButton button : buttons) {
            if (button != null && button.isChocolate()) {
                chocolate = button;
                break;
            }
        }
        if (chocolate == null) {
            return false;
        }
        boolean changed = false;
        if (!oldEnabled && chocolate.enabled) {
            chocolate.enabled = false;
            changed = true;
        }
        if (oldSlot != CHOCOLATE_DEFAULT_SLOT && oldSlot != chocolate.slot
                && slotProblem(oldSlot, buttons, chocolate) == null) {
            chocolate.slot = oldSlot;
            changed = true;
        }
        return changed;
    }

    // ------------------------------------------------------------------ cooldown

    /**
     * One command per click, and never two within {@link #COOLDOWN_MS} - across all buttons. A double
     * click, a held button or a lagging menu that is clicked again still sends a single command.
     */
    public static final class Cooldown {

        private long lastFiredAt = Long.MIN_VALUE;

        /** Whether a command may be sent at {@code now}; records the send when it may. */
        public boolean tryFire(long now) {
            if (lastFiredAt != Long.MIN_VALUE && now - lastFiredAt < COOLDOWN_MS) {
                return false;
            }
            lastFiredAt = now;
            return true;
        }
    }

    private static Map<Integer, String> hypixelButtons() {
        Map<Integer, String> map = new LinkedHashMap<>();
        map.put(13, "Stats & Equipment");
        map.put(19, "Your Skills");
        map.put(20, "Collections");
        map.put(21, "Recipe Book");
        map.put(22, "SkyBlock Leveling");
        map.put(23, "Quests & Chapters");
        map.put(24, "Calendar and Events");
        map.put(25, "Storage");
        map.put(29, "Your Bags");
        map.put(30, "Pets");
        map.put(31, "Crafting Table");
        map.put(32, "Loadouts");
        map.put(33, "Personal Bank");
        map.put(47, "Fast Travel");
        map.put(48, "Profile Management");
        map.put(49, "Close");
        map.put(50, "Settings");
        map.put(51, "Booster Cookie");
        return Collections.unmodifiableMap(map);
    }
}
