/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.chat.command;

import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.network.chat.Component;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.SBSFiles;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The best friends this client saw being added or read off the player's own list, for Party Commands' Trust Best Friends.
 *
 * <p>Kept per Minecraft account in {@link SBSFiles#bestFriendsFile()}, apart from the hand-typed
 * {@code trustedNames}: a removal here never touches a name the player typed. The file is not part of
 * {@code SBSConfig}, so names of other people never enter a shared or exported config.
 *
 * <p>Only {@link BestFriendLine} and {@link BestFriendList} change the list. It is kept whether or not the switch is on, so the
 * switch does not start from an empty list; nothing reads it while it is off. Client thread only, the
 * file is written on {@link SbsExecutors#io()}.
 */
public final class BestFriends {

    private static final BestFriends INSTANCE = new BestFriends();

    /** Account id -> names, in the order they were added. */
    private Map<String, List<String>> byAccount;

    BestFriends() {
    }

    public static BestFriends getInstance() {
        return INSTANCE;
    }

    /** One system message of the server (never one of ours, never signed player chat). */
    public void onServerMessage(String raw) {
        BestFriendLine.Change change = BestFriendLine.parse(raw);
        String account = account();
        if (change == null || account == null || !apply(account, change)) {
            return;
        }
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][PartyCmd] best friend list: one name {}",
                change.added() ? "added" : "removed");
        save();
    }

    /**
     * A page of the list the player asked Hypixel for. It only adds names: a friend on another page is no
     * removal.
     */
    public void onListMessage(Component message) {
        List<String> names = BestFriendList.names(message);
        String account = account();
        if (names.isEmpty() || account == null) {
            return;
        }
        int added = addAll(account, names);
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][PartyCmd] best friend list read: {} name(s), {} new",
                names.size(), added);
        if (added > 0) {
            save();
        }
    }

    /** Whether {@code name} is a known best friend of the account that is playing. */
    public boolean contains(String name) {
        String account = account();
        return account != null && contains(account, name);
    }

    /** The known best friends of the account that is playing. */
    public List<String> names() {
        String account = account();
        return account == null ? List.of() : List.copyOf(all().getOrDefault(account, List.of()));
    }

    /** Empties the list of the account that is playing. */
    public void forgetAll() {
        String account = account();
        if (account != null && all().remove(account) != null) {
            save();
        }
    }

    // ------------------------------------------------------------------ the list

    /** Returns whether the list changed. */
    boolean apply(String account, BestFriendLine.Change change) {
        List<String> names = all().computeIfAbsent(account, key -> new ArrayList<>());
        boolean known = contains(account, change.name());
        if (change.added() == known) {
            return false;
        }
        return change.added() ? names.add(change.name())
                : names.removeIf(name -> name.equalsIgnoreCase(change.name()));
    }

    /** Adds every name; returns how many were new. */
    int addAll(String account, List<String> names) {
        int added = 0;
        for (String name : names) {
            if (apply(account, new BestFriendLine.Change(name, true))) {
                added++;
            }
        }
        return added;
    }

    boolean contains(String account, String name) {
        for (String known : all().getOrDefault(account, List.of())) {
            if (known.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ file

    private Map<String, List<String>> all() {
        if (byAccount == null) {
            byAccount = load(SBSFiles.bestFriendsFile());
        }
        return byAccount;
    }

    /** The file's lists. An unreadable file trusts nobody and is kept aside, not overwritten. */
    static Map<String, List<String>> load(Path path) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (!Files.isRegularFile(path)) {
            return out;
        }
        try {
            Map<String, List<String>> read = SBSFiles.GSON.fromJson(
                    Files.readString(path, StandardCharsets.UTF_8),
                    new TypeToken<Map<String, List<String>>>() { }.getType());
            if (read != null) {
                read.forEach((account, names) -> {
                    if (names != null) {
                        List<String> kept = new ArrayList<>(names);
                        kept.removeIf(java.util.Objects::isNull);
                        out.put(account, kept);
                    }
                });
            }
        } catch (Exception e) {
            out.clear();
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][PartyCmd] could not read the best friend list: {}",
                    e.toString());
            try {
                Files.move(path, path.resolveSibling(path.getFileName() + ".corrupt-" + System.currentTimeMillis()));
            } catch (Exception kept) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][PartyCmd] could not keep it aside: {}", kept.toString());
            }
        }
        return out;
    }

    private void save() {
        String json = SBSFiles.GSON.toJson(all());
        Path path = SBSFiles.bestFriendsFile();
        SbsExecutors.io().execute(() -> {
            try {
                SBSFiles.ensureParent(path);
                Path temp = path.resolveSibling(path.getFileName() + ".tmp");
                Files.writeString(temp, json, StandardCharsets.UTF_8);
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][PartyCmd] could not write the best friend list: {}",
                        e.toString());
            }
        });
    }

    /** The account that is playing, or {@code null} while it is not known. */
    private static String account() {
        Minecraft minecraft = Minecraft.getInstance();
        User user = minecraft == null ? null : minecraft.getUser();
        return user == null || user.getProfileId() == null ? null
                : user.getProfileId().toString().toLowerCase(Locale.ROOT);
    }
}
