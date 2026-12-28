/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.relics.logic;

import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/** Which relics this SkyBlock profile has found, by their number. */
public final class SpiderRelicStore implements ProfileScopedStore {

    private static final SpiderRelicStore INSTANCE = new SpiderRelicStore();
    private static final String FILE = "spider_relics.json";

    private static final class Persisted {
        Set<Integer> found = new TreeSet<>();
    }

    private Persisted state = new Persisted();
    private boolean loaded;

    private SpiderRelicStore() {
        ProfileContext.getInstance().register(this);
    }

    public static SpiderRelicStore getInstance() {
        return INSTANCE;
    }

    /** False until the profile is known; the record is empty until then and must not be drawn from. */
    public boolean ready() {
        return ProfileContext.getInstance().known();
    }

    public synchronized boolean isFound(int number) {
        ensureLoaded();
        return state.found.contains(number);
    }

    public synchronized int count() {
        ensureLoaded();
        return state.found.size();
    }

    /** Sets one relic's state. Returns whether that changed anything. */
    public synchronized boolean set(int number, boolean found) {
        ensureLoaded();
        boolean changed = found ? state.found.add(number) : state.found.remove(number);
        if (changed) {
            save();
        }
        return changed;
    }

    public synchronized void reset() {
        ensureLoaded();
        state.found.clear();
        save();
    }

    private void ensureLoaded() {
        if (!loaded) {
            reloadProfile();
        }
    }

    @Override
    public synchronized void reloadProfile() {
        Persisted read = null;
        Path path = ProfileContext.getInstance().file(FILE);
        if (Files.isRegularFile(path)) {
            try {
                read = SBSFiles.GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Persisted.class);
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][SpiderRelics] could not read {} ({})", FILE, e.toString());
            }
        }
        state = read == null || read.found == null ? new Persisted() : read;
        loaded = true;
    }

    @Override
    public synchronized void flushProfile() {
        if (loaded) {
            save();
        }
    }

    private void save() {
        if (!ready()) {
            return;
        }
        try {
            Path path = ProfileContext.getInstance().file(FILE);
            Files.createDirectories(path.getParent());
            Files.writeString(path, SBSFiles.GSON.toJson(state), StandardCharsets.UTF_8);
        } catch (Exception e) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][SpiderRelics] could not write {}", FILE, e);
        }
    }
}
