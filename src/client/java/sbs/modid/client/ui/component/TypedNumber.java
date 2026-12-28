/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.ui.component;

/** The rules for a number typed into a {@link SciFiRangeSlider}, free of any widget so they can be tested. */
final class TypedNumber {

    private TypedNumber() {
    }

    /** Whether {@code codepoint} may be typed at all; the minus only in a range that goes below zero. */
    static boolean allows(int codepoint, int min) {
        return codepoint >= '0' && codepoint <= '9' || codepoint == '-' && min < 0;
    }

    /** {@code text} without everything that is not part of a number, for pasted text. */
    static String clean(String text, int min) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (allows(c, min) && (c != '-' || out.isEmpty())) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** The number in {@code text} clamped to {@code min..max}, or {@code null} when there is none. */
    static Integer parse(String text, int min, int max) {
        String number = clean(text, min);
        if (number.isEmpty() || number.equals("-")) {
            return null;
        }
        long value;
        try {
            value = Long.parseLong(number);
        } catch (NumberFormatException tooLong) {
            // Only digits are left, so the number is merely longer than a long: the nearest end it is.
            value = number.startsWith("-") ? min : max;
        }
        return (int) Math.clamp(value, (long) min, (long) max);
    }

    /** How many characters the longest number of the range has. */
    static int maxLength(int min, int max) {
        return Math.max(String.valueOf(min).length(), String.valueOf(max).length());
    }

    /** {@code halves} as the number it stands for: 5 is "2.5", 6 is "3". */
    static String half(int halves) {
        return halves % 2 == 0 ? String.valueOf(halves / 2) : halves / 2 + ".5";
    }

    /** The typed number in halves, rounded to the nearest and clamped; for a range without negatives. */
    static Integer parseHalf(String text, int min, int max) {
        try {
            return (int) Math.clamp(Math.round(Double.parseDouble(text.trim().replace(',', '.')) * 2), (long) min, max);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
