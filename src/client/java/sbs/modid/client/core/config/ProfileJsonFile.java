/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.config;

import com.google.gson.JsonSyntaxException;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * One small JSON file per account and SkyBlock profile, for a {@link ProfileScopedStore} that keeps
 * its whole state in one Gson object. Owns the load and save rules every such store repeats:
 *
 * <ul>
 *   <li>nothing is read or written while the profile is unknown - the placeholder's path is not
 *       this profile's, so the load is retried once it is known;</li>
 *   <li>a file from a newer schema is used but never overwritten;</li>
 *   <li>a corrupt file is left as it is and logged, the store runs empty;</li>
 *   <li>writes are serialised on the client thread and written on {@link SbsExecutors#io()}.</li>
 * </ul>
 *
 * <p>Not thread-safe on its own: callers hold their store's lock around {@link #get()} and
 * {@link #save()}.
 *
 * @param <T> the file's Gson shape; it carries an {@code int schemaVersion} read through
 *            {@code schemaOf}
 */
public final class ProfileJsonFile<T> {

    /** Reads the schema version of a loaded value. */
    public interface SchemaOf<T> {
        int schemaVersion(T value);
    }

    private final String name;
    private final String logTag;
    private final Class<T> type;
    private final Supplier<T> empty;
    private final SchemaOf<T> schemaOf;
    private final int schemaVersion;

    private T value;
    private boolean loaded;
    private boolean readOnly;

    public ProfileJsonFile(String name, String logTag, Class<T> type, Supplier<T> empty,
                           SchemaOf<T> schemaOf, int schemaVersion) {
        this.name = name;
        this.logTag = logTag;
        this.type = type;
        this.empty = empty;
        this.schemaOf = schemaOf;
        this.schemaVersion = schemaVersion;
        this.value = empty.get();
    }

    /** The current value, loading it first if the profile has become known; {@code null} until then. */
    public T get() {
        if (!loaded) {
            reload();
        }
        return loaded && ProfileContext.getInstance().known() ? value : null;
    }

    /** Drops the in-memory value and reads the current profile's file. */
    public void reload() {
        value = empty.get();
        loaded = false;
        readOnly = false;
        if (!ProfileContext.getInstance().known()) {
            return;
        }
        Path path = ProfileContext.getInstance().file(name);
        if (!Files.isRegularFile(path)) {
            loaded = true;
            return;
        }
        try {
            T read = SBSFiles.GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), type);
            if (read != null) {
                readOnly = schemaOf.schemaVersion(read) > schemaVersion;
                value = read;
            }
            loaded = true;
        } catch (JsonSyntaxException corrupt) {
            readOnly = true;
            loaded = true;
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][{}] {} is unreadable ({}) - left as it is",
                    logTag, name, corrupt.toString());
        } catch (Exception transientFailure) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][{}] could not read {} yet ({})", logTag, name,
                    transientFailure.toString());
        }
    }

    /** Writes the current value; a no-op before it was loaded or for a newer client's file. */
    public void save() {
        if (!loaded || readOnly || !ProfileContext.getInstance().known()) {
            return;
        }
        Path path = ProfileContext.getInstance().file(name);
        String json = SBSFiles.GSON.toJson(value);
        SbsExecutors.io().execute(() -> {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, json, StandardCharsets.UTF_8);
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][{}] could not write {}: {}", logTag, name, e.toString());
            }
        });
    }
}
