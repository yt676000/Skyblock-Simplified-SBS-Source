/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.sacks.logic;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.core.item.ItemAnalysis;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.core.util.SackBreakdown;
import sbs.modid.client.economy.recipe.logic.SkyBlockItemCatalog;
import sbs.modid.client.helper.storage.StorageIndex;
import sbs.modid.client.helper.storage.StorageSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How much of each item the sacks hold <b>now</b>: what every sack showed the last time it was open
 * ({@link StorageIndex}), plus what the {@code [Sacks]} chat summaries reported since.
 *
 * <p>The menu alone goes stale the moment something is collected, and the chat alone has no starting
 * point. For an item whose sack was never opened only the changes are known, so the amount is what
 * came in since - a floor, not the total.
 *
 * <p>Needs Hypixel's own sack messages switched on; without them this is the last opened state.
 * Client thread only.
 */
public final class SackStock implements ProfileScopedStore {

    private static final SackStock INSTANCE = new SackStock();
    private static final String FILE = "sack_changes.json";
    private static final Pattern PERIOD = Pattern.compile("\\(Last (\\d+)s\\.?\\)");

    /**
     * What chat reported for one item since {@code base}, the time its sack was last read
     * ({@code 0} = never). A sack read again has a new time, which retires the change.
     */
    static final class Change {
        long base;
        long delta;

        Change() {
        }

        Change(long base, long delta) {
            this.base = base;
            this.delta = delta;
        }
    }

    private static final class Persisted {
        Map<String, Change> changes = new HashMap<>();
    }

    /** One item as the sack menus last showed it. */
    private record Seen(long amount, long readAt) {
    }

    private Map<String, Change> changes = new HashMap<>();
    private boolean loaded;
    private int revision;

    private int seenRevision = Integer.MIN_VALUE;
    private Map<String, Seen> seen = Map.of();
    private Map<String, String> idByName = Map.of();
    private boolean anySackRead;

    private SackStock() {
        ProfileContext.getInstance().register(this);
    }

    public static SackStock getInstance() {
        return INSTANCE;
    }

    /** Changes with every booked message, profile switch and sack read. */
    public int revision() {
        ensureLoaded();
        return 31 * StorageIndex.getInstance().revision() + revision;
    }

    /** Whether any sack of items has ever been read on this profile (the Sack of Sacks is a list of sacks). */
    public boolean anySackRead() {
        refreshSeen();
        return anySackRead;
    }

    /** SkyBlock id to amount, only what is above zero. A fresh map. */
    public Map<String, Long> amounts() {
        ensureLoaded();
        refreshSeen();
        Map<String, Long> out = new HashMap<>();
        seen.forEach((id, s) -> {
            long amount = total(s.amount(), s.readAt(), changes.get(id));
            if (amount > 0) {
                out.put(id, amount);
            }
        });
        changes.forEach((id, change) -> {
            if (!seen.containsKey(id) && total(0, 0, change) > 0) {
                out.put(id, total(0, 0, change));
            }
        });
        return out;
    }

    /** Books a {@code [Sacks] +12 items. (Last 5s.)} message from its hover breakdown. */
    public void onChat(String plain, Component message) {
        if (plain == null || !plain.startsWith("[Sacks]") || !ProfileContext.getInstance().known()) {
            return;
        }
        Map<String, Long> reported = SackBreakdown.changes(message);
        if (reported.isEmpty()) {
            return;
        }
        ensureLoaded();
        refreshSeen();
        Matcher period = PERIOD.matcher(plain);
        long from = System.currentTimeMillis() - (period.find() ? Integer.parseInt(period.group(1)) * 1000L : 0);
        boolean changed = false;
        for (Map.Entry<String, Long> entry : reported.entrySet()) {
            String id = idOf(entry.getKey());
            if (id != null) {
                Seen s = seen.get(id);
                changed |= book(changes, id, entry.getValue(), s == null ? 0 : s.readAt(), from);
            }
        }
        if (changed) {
            revision++;
            save();
        }
    }

    /**
     * Adds one reported change on top of the sack read at {@code base}. A message whose period began
     * before that read is dropped: the menu already showed at least part of it, and counting an item
     * twice is worse than missing a few seconds of it.
     */
    static boolean book(Map<String, Change> changes, String id, long delta, long base, long periodStart) {
        if (periodStart < base) {
            return false;
        }
        Change current = changes.get(id);
        if (current == null || current.base != base) {
            changes.put(id, new Change(base, delta));
        } else {
            current.delta += delta;
        }
        // Nothing is known below zero for a sack never read: a loss there says only "there was some".
        if (base == 0 && changes.get(id).delta < 0) {
            changes.get(id).delta = 0;
        }
        return true;
    }

    /** The amount now, from what the menu showed at {@code readAt} and the change booked on top of it. */
    static long total(long stored, long readAt, Change change) {
        return Math.max(0, stored + (change != null && change.base == readAt ? change.delta : 0));
    }

    private String idOf(String name) {
        String id = idByName.get(name.toLowerCase(Locale.ROOT));
        if (id != null) {
            return id;
        }
        SkyBlockItemCatalog.Entry entry = SkyBlockItemCatalog.getInstance().byName(name);
        return entry == null ? null : entry.id.toUpperCase(Locale.ROOT);
    }

    /** Folds the sack snapshots to one entry per item; only when one of them changed. */
    private void refreshSeen() {
        StorageIndex index = StorageIndex.getInstance();
        int current = index.revision();
        if (current == seenRevision) {
            return;
        }
        Map<String, Seen> next = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        boolean read = false;
        for (StorageIndex.Snapshot snapshot : index.snapshotsOf(StorageSource.Kind.SACKS)) {
            read |= !snapshot.source().id().equals("sack:sack of sacks");
            for (ItemStack stack : snapshot.items()) {
                String id = stack == null || stack.isEmpty() ? null : ItemAnalysis.of(stack).id();
                if (id == null || id.isEmpty()) {
                    continue;
                }
                long stored = SackContents.storedAmount(stack);
                long amount = stored == SackContents.UNKNOWN ? stack.getCount() : stored;
                next.merge(id.toUpperCase(Locale.ROOT), new Seen(amount, snapshot.capturedAt()),
                        (a, b) -> new Seen(a.amount() + b.amount(), Math.max(a.readAt(), b.readAt())));
                names.putIfAbsent(PlainText.strip(stack.getHoverName().getString()).trim().toLowerCase(Locale.ROOT),
                        id.toUpperCase(Locale.ROOT));
            }
        }
        seen = next;
        idByName = names;
        anySackRead = read;
        seenRevision = current;
    }

    // ------------------------------------------------------------------ persistence

    private void ensureLoaded() {
        if (!loaded) {
            reloadProfile();
        }
    }

    @Override
    public void reloadProfile() {
        Map<String, Change> read = new HashMap<>();
        Path path = ProfileContext.getInstance().file(FILE);
        if (Files.isRegularFile(path)) {
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                Persisted parsed = SBSFiles.GSON.fromJson(reader, Persisted.class);
                if (parsed != null && parsed.changes != null) {
                    parsed.changes.forEach((id, change) -> {
                        if (id != null && change != null) {
                            read.put(id, change);
                        }
                    });
                }
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Sacks] could not read {} ({})", FILE, e.toString());
            }
        }
        changes = read;
        loaded = true;
        revision++;
    }

    @Override
    public void flushProfile() {
        // Every booked message is already queued on the io thread.
    }

    private void save() {
        Path path = ProfileContext.getInstance().file(FILE);
        Persisted out = new Persisted();
        out.changes = changes;
        String json = SBSFiles.GSON.toJson(out);
        SbsExecutors.io().execute(() -> {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, json, StandardCharsets.UTF_8);
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Sacks] could not write {}", FILE, e);
            }
        });
    }
}
