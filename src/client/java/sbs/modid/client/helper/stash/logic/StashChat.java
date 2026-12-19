/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.stash.logic;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hypixel's stash notice, colour-stripped. The wording below is from memory of the game and other
 * mods' parsers, <b>not yet captured in an SBS log (unverified)</b>:
 * <pre>
 * You have 12 items stashed away!
 * You have 1 material stashed away!
 * </pre>
 * Kept free of Minecraft so the unit test can run it.
 */
public final class StashChat {

    /** What sits in the stash: an item stash or a material (sack) stash. */
    public enum Kind { ITEMS, MATERIALS }

    /** One notice: how many of which kind. */
    public record Notice(Kind kind, long amount) {
    }

    public static final String[] LITERALS = {"stashed away"};

    private static final Pattern NOTICE = Pattern.compile(
            "^You have ([0-9][0-9,]*) (items?|materials?) stashed away!?$");

    private StashChat() {
    }

    /** The notice on one colour-stripped line, or {@code null}. */
    public static Notice parse(String plain) {
        if (plain == null || !plain.contains("stashed away")) {
            return null;
        }
        Matcher m = NOTICE.matcher(plain.strip());
        if (!m.matches()) {
            return null;
        }
        try {
            long amount = Long.parseLong(m.group(1).replace(",", ""));
            Kind kind = m.group(2).startsWith("item") ? Kind.ITEMS : Kind.MATERIALS;
            return new Notice(kind, amount);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
