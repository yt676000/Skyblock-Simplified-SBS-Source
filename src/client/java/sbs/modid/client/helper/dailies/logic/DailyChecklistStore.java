/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies.logic;

import com.google.gson.JsonSyntaxException;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.helper.dailies.model.DailyState;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Today's daily flags for this account + profile, kept in {@code daily_checklist.json} in the profile's
 * directory so a restart does not forget a Fetchur already handed in.
 *
 * <p>Follows {@code BingoStore}'s rules (nothing latched while the profile is unknown, nothing written
 * under the placeholder, an unreadable or newer file is never overwritten), except that the write
 * itself goes to {@link SbsExecutors#io()}: the JSON is built on the client thread and only the text
 * crosses over.
 */
public final class DailyChecklistStore implements ProfileScopedStore {

    private static final String FILE = "daily_checklist.json";
    private static final int SCHEMA_VERSION = 1;

    private DailyState state = new DailyState();
    private boolean loaded;
    private boolean unreadable;

    private static final DailyChecklistStore INSTANCE = new DailyChecklistStore();

    private DailyChecklistStore() {
        ProfileContext.getInstance().register(this);
    }

    public static DailyChecklistStore getInstance() {
        return INSTANCE;
    }

    /** The state rolled onto {@code today}, or null while the profile is not known. Client thread. */
    public synchronized DailyState state(String today) {
        if (!loaded) {
            reloadProfile();
        }
        if (!loaded || !ProfileContext.getInstance().known()) {
            return null;
        }
        if (state.rollTo(today)) {
            save();
        }
        return state;
    }

    /** Queues a write of the current state. Client thread. */
    public synchronized void save() {
        if (!loaded || unreadable || !ProfileContext.getInstance().known()) {
            return;
        }
        state.schemaVersion = SCHEMA_VERSION;
        String json = SBSFiles.GSON.toJson(state);
        Path path = ProfileContext.getInstance().file(FILE);
        SbsExecutors.io().execute(() -> write(path, json));
    }

    private static void write(Path path, String json) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, json, StandardCharsets.UTF_8);
        } catch (Exception e) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Dailies] could not write {}: {}", FILE, e.toString());
        }
    }

    @Override
    public synchronized void reloadProfile() {
        state = new DailyState();
        unreadable = false;
        loaded = false;
        if (!ProfileContext.getInstance().known()) {
            return;
        }
        Path path = ProfileContext.getInstance().file(FILE);
        if (!Files.isRegularFile(path)) {
            loaded = true;
            return;
        }
        try {
            DailyState read = SBSFiles.GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8),
                    DailyState.class);
            if (read != null) {
                if (read.day == null) {
                    read.day = "";
                }
                unreadable = read.schemaVersion > SCHEMA_VERSION;
                state = read;
            }
            loaded = true;
        } catch (JsonSyntaxException corrupt) {
            unreadable = true;
            loaded = true;
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Dailies] {} is unreadable ({}) - left as it is",
                    FILE, corrupt.toString());
        } catch (Exception transientFailure) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Dailies] could not read {} yet ({})", FILE,
                    transientFailure.toString());
        }
    }

    @Override
    public synchronized void flushProfile() {
        if (loaded) {
            save();
        }
    }
}
