/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.slayer.model;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads which mode a Blaze slayer dagger is switched to, from plain strings so it can be tested
 * without a game. The lore line {@code Attuned: Spirit} is the truth and is tried first; the
 * sword material (item id or item-model id) is the fallback for a stack whose lore is not there yet.
 *
 * <p>Material ↔ mode: stone Ashen, gold Auric, iron Spirit, diamond Crystal. The pair a dagger can
 * flip between follows from the material, so no dagger names are hard-coded here.
 */
public final class BlazeDaggerReader {

    private static final Pattern ATTUNED =
            Pattern.compile("^\\s*Attuned:\\s*(ASHEN|SPIRIT|AURIC|CRYSTAL)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLOR_CODE = Pattern.compile("§.");

    private BlazeDaggerReader() {
    }

    /** The mode named on an {@code Attuned:} lore line, or {@code null} when no line names one. */
    public static BlazeAttunement fromLore(List<String> lines) {
        if (lines == null) {
            return null;
        }
        for (String raw : lines) {
            if (raw == null) {
                continue;
            }
            Matcher m = ATTUNED.matcher(COLOR_CODE.matcher(raw).replaceAll(""));
            if (m.find()) {
                return BlazeAttunement.valueOf(m.group(1).toUpperCase(Locale.ROOT));
            }
        }
        return null;
    }

    /**
     * The mode a sword id stands for ({@code minecraft:golden_sword}, or an item-model id that names
     * the material), or {@code null} for anything that is not one of the four swords.
     */
    public static BlazeAttunement fromMaterial(String id) {
        if (id == null) {
            return null;
        }
        String s = id.toLowerCase(Locale.ROOT);
        int colon = s.indexOf(':');
        if (colon >= 0) {
            s = s.substring(colon + 1);
        }
        return switch (s) {
            case "stone_sword" -> BlazeAttunement.ASHEN;
            case "golden_sword" -> BlazeAttunement.AURIC;
            case "iron_sword" -> BlazeAttunement.SPIRIT;
            case "diamond_sword" -> BlazeAttunement.CRYSTAL;
            default -> null;
        };
    }

    /** Lore first, then the item model, then the base item. {@code null} when none names a mode. */
    public static BlazeAttunement read(List<String> lore, String itemModelId, String itemId) {
        BlazeAttunement mode = fromLore(lore);
        if (mode == null) {
            mode = fromMaterial(itemModelId);
        }
        if (mode == null) {
            mode = fromMaterial(itemId);
        }
        return mode;
    }
}
