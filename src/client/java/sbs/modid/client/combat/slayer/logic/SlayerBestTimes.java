/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.combat.slayer.logic;

import com.google.gson.reflect.TypeToken;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.combat.carry.model.SlayerBoss;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Best slayer kill time per boss and tier, per account and SkyBlock profile. A kill time runs from
 * the sidebar's "Slay the boss!" (the spawn) to the "SLAYER BOSS SLAIN" chat line; both ends are
 * read by {@link SlayerTracker}, which books each kill here.
 *
 * <p>Keys are {@code BOSS:TIER} ({@code REVENANT:4}); values are milliseconds. A kill whose tier is
 * unknown (0) is shown as the last kill but never becomes a best, so it cannot poison a tier.
 */
public final class SlayerBestTimes implements ProfileScopedStore {

    private static final SlayerBestTimes INSTANCE = new SlayerBestTimes();
    private static final String FILE = "slayer_best_times.json";
    /** Shorter than any real kill: a spawn missed and booked late would otherwise set a fake record. */
    static final long MIN_PLAUSIBLE_MS = 1_000L;
    /** Longer than a slayer quest may run; anything above is a stale spawn time. */
    static final long MAX_PLAUSIBLE_MS = 10 * 60_000L;

    private final Map<String, Long> best = new HashMap<>();
    private volatile boolean loaded;

    private SlayerBestTimes() {
        ProfileContext.getInstance().register(this);
    }

    public static SlayerBestTimes getInstance() {
        return INSTANCE;
    }

    static String key(SlayerBoss boss, int tier) {
        return boss.name() + ":" + tier;
    }

    /** Whether {@code ms} is a kill time worth keeping at all. */
    static boolean plausible(long ms) {
        return ms >= MIN_PLAUSIBLE_MS && ms <= MAX_PLAUSIBLE_MS;
    }

    /** The best time for this boss and tier in ms, or 0 when there is none yet. */
    public synchronized long best(SlayerBoss boss, int tier) {
        ensureLoaded();
        if (boss == null || tier <= 0) {
            return 0;
        }
        Long ms = best.get(key(boss, tier));
        return ms == null ? 0 : ms;
    }

    /**
     * Books one kill. Returns {@code true} when it is a new best for its boss and tier (a first kill
     * of a tier counts as one), and saves the store in that case.
     */
    public synchronized boolean record(SlayerBoss boss, int tier, long ms) {
        ensureLoaded();
        if (!recordInto(best, boss, tier, ms)) {
            return false;
        }
        save();
        return true;
    }

    /** The pure rule behind {@link #record}, kept apart so it can be tested without a profile. */
    static boolean recordInto(Map<String, Long> map, SlayerBoss boss, int tier, long ms) {
        if (boss == null || tier <= 0 || !plausible(ms)) {
            return false;
        }
        String key = key(boss, tier);
        Long old = map.get(key);
        if (old != null && old <= ms) {
            return false;
        }
        map.put(key, ms);
        return true;
    }

    // ------------------------------------------------------------------ persistence

    private Path file() {
        return ProfileContext.getInstance().file(FILE);
    }

    private void ensureLoaded() {
        if (!loaded) {
            reloadProfile();
        }
    }

    @Override
    public synchronized void reloadProfile() {
        best.clear();
        try {
            Path path = file();
            if (Files.isRegularFile(path)) {
                try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    Map<String, Long> read = SBSFiles.GSON.fromJson(reader,
                            new TypeToken<HashMap<String, Long>>() { }.getType());
                    if (read != null) {
                        read.forEach((k, v) -> {
                            if (k != null && v != null && plausible(v)) {
                                best.put(k.toUpperCase(Locale.ROOT), v);
                            }
                        });
                    }
                }
            }
        } catch (Exception e) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Slayer] could not read {} ({})", FILE, e.toString());
        }
        loaded = true;
    }

    @Override
    public void flushProfile() {
        if (loaded) {
            save();
        }
    }

    private synchronized void save() {
        // "default" is the placeholder before the profile context knows where it is.
        if (ProfileContext.getInstance().profile().equals("default")) {
            return;
        }
        String json = SBSFiles.GSON.toJson(new HashMap<>(best));
        Path path = file();
        SbsExecutors.io().execute(() -> {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, json, StandardCharsets.UTF_8);
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Slayer] could not write {}", FILE, e);
            }
        });
    }
}
