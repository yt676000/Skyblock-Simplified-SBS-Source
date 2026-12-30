/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.splits.logic;

import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.dungeons.splits.model.SplitPlan;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * The fastest run per floor, section by section, for one account and SkyBlock profile. It is one
 * whole run, not the best of each section taken from different runs. Client thread only; the file
 * write goes to {@link SbsExecutors#io()}.
 */
public final class SplitBestStore implements ProfileScopedStore {

    private static final String FILE = "dungeon_splits.json";

    private static final SplitBestStore INSTANCE = new SplitBestStore();

    /** The on-disk shape: floor label to section id to milliseconds. */
    private static final class Persisted {
        Map<String, Map<String, Long>> best = new TreeMap<>();
    }

    private Persisted state = new Persisted();
    private boolean loaded;

    private SplitBestStore() {
        ProfileContext.getInstance().register(this);
    }

    public static SplitBestStore getInstance() {
        return INSTANCE;
    }

    /** The best run's section times, or {@code null} when there is none that fits the plan. */
    public Map<String, Long> best(SplitPlan plan) {
        if (!loaded) {
            reloadProfile();
        }
        Map<String, Long> times = state.best.get(plan.floor());
        if (times == null) {
            return null;
        }
        for (SplitPlan.Section section : plan.sections()) {
            if (times.get(section.id()) == null) {
                return null;
            }
        }
        return times;
    }

    /** Keeps the run when it beats the stored one. */
    public void offer(SplitPlan plan, Map<String, Long> times) {
        Map<String, Long> old = best(plan);
        if (old != null && total(old) <= total(times)) {
            return;
        }
        state.best.put(plan.floor(), times);
        save();
    }

    public static long total(Map<String, Long> times) {
        long sum = 0;
        for (long time : times.values()) {
            sum += time;
        }
        return sum;
    }

    @Override
    public void reloadProfile() {
        state = new Persisted();
        loaded = true;
        Path path = ProfileContext.getInstance().file(FILE);
        if (!Files.isRegularFile(path)) {
            return;
        }
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            Persisted read = SBSFiles.GSON.fromJson(reader, Persisted.class);
            if (read != null && read.best != null) {
                state = read;
            }
        } catch (IOException | RuntimeException e) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Dungeon] could not read {} ({})", FILE, e.toString());
        }
    }

    @Override
    public void flushProfile() {
        // Every change is written when it is made.
    }

    private void save() {
        if (!ProfileContext.getInstance().known()) {
            return;
        }
        Path path = ProfileContext.getInstance().file(FILE);
        String json = SBSFiles.GSON.toJson(state);
        SbsExecutors.io().execute(() -> {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, json, StandardCharsets.UTF_8);
            } catch (IOException e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Dungeon] could not write {} ({})", FILE, e.toString());
            }
        });
    }
}
