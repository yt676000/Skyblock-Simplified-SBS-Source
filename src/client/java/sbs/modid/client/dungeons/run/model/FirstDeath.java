/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.run.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure rules for the first death of a run: who it was, whether their pets hold a legendary Spirit pet,
 * and what that means for the score.
 */
public final class FirstDeath {

    /** Who died first, as far as this client knows. */
    public enum Victim { UNKNOWN, SELF, TEAMMATE }

    /**
     * The line of a death inside a run: "☠ Name was killed by Skeletor and became a ghost." The ghost
     * part exists in dungeons only. Anchored at the start, so a party message quoting it never counts.
     */
    private static final Pattern LINE =
            Pattern.compile("^\\s*☠ (\\w{1,16}) .*\\bbecame a ghost\\.?\\s*$");

    private FirstDeath() {
    }

    /** The pattern for the chat registry. */
    public static Pattern line() {
        return LINE;
    }

    /** The name in a death line (colour codes already stripped), or null when it is not one. */
    public static String victim(String line) {
        Matcher matcher = line == null ? null : LINE.matcher(line);
        return matcher != null && matcher.find() ? matcher.group(1) : null;
    }

    /** Whether the named player is the local one; Hypixel may write "You" instead of the name. */
    public static boolean isSelf(String victim, String ownName) {
        return victim.equalsIgnoreCase("You") || victim.equalsIgnoreCase(ownName);
    }

    /**
     * Whether a computed Player Viewer profile owns a legendary Spirit pet. Null when the profile shows
     * no pets at all: that is a section that did not load, not an answer.
     */
    public static Boolean ownsSpirit(JsonObject view) {
        if (view == null || !(view.get("pets") instanceof JsonArray pets) || pets.isEmpty()) {
            return null;
        }
        for (JsonElement element : pets) {
            if (element instanceof JsonObject pet && "SPIRIT".equals(text(pet, "type"))
                    && "LEGENDARY".equals(text(pet, "tier"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the first death costs one point instead of two. The pet of the player who died first
     * decides; without that answer it stays with the player's own pet.
     *
     * @param victimHasSpirit the teammate's answer, null while it is not known
     */
    public static boolean reduced(Victim victim, boolean ownSpirit, Boolean victimHasSpirit) {
        return victim == Victim.TEAMMATE && victimHasSpirit != null ? victimHasSpirit : ownSpirit;
    }

    private static String text(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }
}
