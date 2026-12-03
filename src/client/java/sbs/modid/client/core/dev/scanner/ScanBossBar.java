/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.dev.scanner;

import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The {@link ScanChannel#BOSSBAR} channel's shape: one event per operation of a
 * {@code ClientboundBossEventPacket}, keyed by a short session-local bar id ({@code b1}, {@code b2},
 * ...) instead of the server's UUID. Progress is rounded to 1e-4, which still resolves 1 HP on a
 * 10 000 HP bar. Pure apart from the id map; the caller redacts the name before it gets here.
 */
public final class ScanBossBar {

    /** The packet's operations, as the {@code type} field writes them. */
    public enum Op {
        ADD("add"), REMOVE("remove"), PROGRESS("progress"), NAME("name"), STYLE("style"),
        PROPERTIES("properties");

        public final String type;

        Op(String type) {
            this.type = type;
        }
    }

    private final Map<UUID, String> ids = new HashMap<>();
    private int next;

    /** The short id for {@code uuid}; a removed bar's id is forgotten, so a re-added bar gets a new one. */
    public String id(UUID uuid, Op op) {
        String id = op == Op.REMOVE ? ids.remove(uuid) : ids.computeIfAbsent(uuid, u -> "b" + ++next);
        return id == null ? "b?" : id;
    }

    public void clear() {
        ids.clear();
    }

    /**
     * Fills {@code event} (already carrying t/tick/wall/ch/type) with the operation's fields. Any
     * argument the operation does not carry is {@code null} / ignored.
     */
    public static JsonObject fill(JsonObject event, String bar, Op op, String name, String nameRaw,
            float progress, String color, String overlay, boolean darken, boolean music, boolean fog) {
        event.addProperty("bar", bar);
        switch (op) {
            case ADD -> {
                event.addProperty("name", name);
                event.addProperty("raw", nameRaw);
                event.addProperty("progress", round(progress));
                event.addProperty("color", color);
                event.addProperty("overlay", overlay);
                event.addProperty("darken", darken);
                event.addProperty("music", music);
                event.addProperty("fog", fog);
            }
            case PROGRESS -> event.addProperty("progress", round(progress));
            case NAME -> {
                event.addProperty("name", name);
                event.addProperty("raw", nameRaw);
            }
            case STYLE -> {
                event.addProperty("color", color);
                event.addProperty("overlay", overlay);
            }
            case PROPERTIES -> {
                event.addProperty("darken", darken);
                event.addProperty("music", music);
                event.addProperty("fog", fog);
            }
            case REMOVE -> {
            }
        }
        return event;
    }

    static double round(float progress) {
        return Math.round(progress * 10_000.0) / 10_000.0;
    }
}
