/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.storage;

import com.google.gson.JsonParseException;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The player's own names for Ender Chest pages and Backpacks, per account + profile
 * ({@code storage_names.json}). Kept apart from the storage cache: that file is rebuilt from what the
 * menus show, these names exist nowhere else.
 *
 * <p>A name belongs to the page or backpack <b>slot</b>, not to the backpack item in it: Hypixel's
 * menus identify a backpack by its slot number only. Client thread; writes go to
 * {@link SbsExecutors#io()}.
 */
public final class StorageNames implements ProfileScopedStore {

    // Above INSTANCE: the constructor registers with ProfileContext, which may load the profile now.
    private static final String FILE = "storage_names.json";

    private static final StorageNames INSTANCE = new StorageNames();

    private final StorageNameBook book = new StorageNameBook();
    private boolean loaded;
    /** The file is corrupt or from a newer build: it is left as it is, and nothing can be renamed. */
    private boolean unreadable;

    private StorageNames() {
        ProfileContext.getInstance().register(this);
    }

    public static StorageNames getInstance() {
        return INSTANCE;
    }

    /** The name to show for a page: the player's, or {@code fallback}. */
    public String label(String id, String fallback) {
        ensureLoaded();
        return book.label(id, fallback);
    }

    /** {@link #label(String, String)} for an indexed storage. */
    public String label(StorageSource source) {
        return label(source.id(), source.displayName());
    }

    public boolean isNamed(String id) {
        ensureLoaded();
        return book.isNamed(id);
    }

    /** Whether a new name could be saved right now. */
    public boolean canRename() {
        ensureLoaded();
        return loaded && !unreadable && ProfileContext.getInstance().known();
    }

    /** Names a page; blank or the default label resets it. */
    public void rename(String id, String name, String defaultLabel) {
        if (canRename() && book.rename(id, name, defaultLabel)) {
            save();
        }
    }

    private void ensureLoaded() {
        if (!loaded && ProfileContext.getInstance().known()) {
            reloadProfile();
        }
    }

    @Override
    public void reloadProfile() {
        book.clear();
        unreadable = false;
        loaded = false;
        if (!ProfileContext.getInstance().known()) {
            return;
        }
        loaded = true;
        Path path = ProfileContext.getInstance().file(FILE);
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            StorageNameBook.Document document = SBSFiles.GSON.fromJson(
                    Files.readString(path, StandardCharsets.UTF_8), StorageNameBook.Document.class);
            unreadable = document != null && document.schemaVersion > StorageNameBook.SCHEMA_VERSION;
            book.load(document);
        } catch (java.io.IOException | JsonParseException e) {
            unreadable = true;
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Storage] {} could not be read ({}) - left as it is",
                    FILE, e.toString());
        }
    }

    /** Nothing to do: every rename is written when it happens. */
    @Override
    public void flushProfile() {
    }

    private void save() {
        String json = SBSFiles.GSON.toJson(book.toDocument());
        Path path = ProfileContext.getInstance().file(FILE);
        SbsExecutors.io().execute(() -> {
            try {
                SBSFiles.ensureParent(path);
                Files.writeString(path, json, StandardCharsets.UTF_8);
            } catch (java.io.IOException e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Storage] could not write {}", FILE, e);
            }
        });
    }
}
