/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.storage;

import java.util.Map;
import java.util.TreeMap;

/**
 * The names a player gave to storage pages, keyed by the page's id ({@code ender_chest:3},
 * {@code backpack:7}). A page without an entry keeps its default label, so resetting a name is
 * removing its entry. Pure - {@link StorageNames} owns the file.
 */
final class StorageNameBook {

    /** Longest name: fits a page card's title row next to its value for ordinary letters. */
    static final int MAX_LENGTH = 24;

    static final int SCHEMA_VERSION = 1;

    /** The file's shape. */
    static final class Document {
        int schemaVersion = SCHEMA_VERSION;
        Map<String, String> names = new TreeMap<>();
    }

    private final Map<String, String> names = new TreeMap<>();

    /** The player's name for a page, or {@code fallback} when it has none. */
    String label(String id, String fallback) {
        String name = names.get(id);
        return name == null ? fallback : name;
    }

    boolean isNamed(String id) {
        return names.containsKey(id);
    }

    /**
     * Names a page; a blank name, or the page's own default label, resets it.
     *
     * @return whether anything changed
     */
    boolean rename(String id, String name, String defaultLabel) {
        String clean = clean(name);
        if (clean.isEmpty() || clean.equals(defaultLabel)) {
            return names.remove(id) != null;
        }
        return !clean.equals(names.put(id, clean));
    }

    Document toDocument() {
        Document out = new Document();
        out.names.putAll(names);
        return out;
    }

    /** Replaces the content with a file's; entries that are unusable are left out. */
    void load(Document document) {
        names.clear();
        if (document == null || document.names == null) {
            return;
        }
        document.names.forEach((id, name) -> {
            String clean = clean(name);
            if (id != null && !clean.isEmpty()) {
                names.put(id, clean);
            }
        });
    }

    void clear() {
        names.clear();
    }

    /** One line, no formatting codes, trimmed, at most {@link #MAX_LENGTH} characters. */
    static String clean(String name) {
        if (name == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        name.codePoints()
                .filter(c -> c != 0x00A7 && !Character.isISOControl(c))
                .forEach(out::appendCodePoint);
        String text = out.toString().strip();
        if (text.length() <= MAX_LENGTH) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(MAX_LENGTH - 1)) ? MAX_LENGTH - 1 : MAX_LENGTH;
        return text.substring(0, end).strip();
    }
}
