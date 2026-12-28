/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What a highlighter has had in sight, kept for a while after it went out of sight. Shared by every
 * highlighter that remembers, so "remembered" means the same thing everywhere.
 *
 * <p>Only a thing the player really saw gets in: the caller reports it with {@link #see} while it is
 * visible, and takes it out with {@link #forget} once it knows the thing is gone.
 *
 * @param <K> what identifies the thing, usually its block
 * @param <V> what is needed to draw it again
 */
public final class SeenMemory<K, V> {

    /**
     * A thing that is missing from the world while the player is this near is gone: picked up, caught or
     * killed. Farther away the client may only have stopped being told about it.
     */
    public static final double KNOWN_RADIUS = 16.0;

    private record Entry<V>(V value, long seenAt) {
    }

    private final Map<K, Entry<V>> entries = new LinkedHashMap<>();

    /** The thing is in sight now. */
    public void see(K key, V value, long now) {
        entries.put(key, new Entry<>(value, now));
    }

    public void forget(K key) {
        entries.remove(key);
    }

    public void forgetIf(Predicate<K> gone) {
        entries.keySet().removeIf(gone);
    }

    /** Whether the player is near enough to {@code place} to know that what is missing there is gone. */
    public static boolean nearEnoughToKnow(BlockPos place, Vec3 player) {
        return Vec3.atCenterOf(place).distanceToSqr(player) <= KNOWN_RADIUS * KNOWN_RADIUS;
    }

    public void clear() {
        entries.clear();
    }

    /**
     * What went out of sight less than {@code limitMs} ago, and nothing that is in sight at
     * {@code now}. Older things are dropped. A limit of 0 remembers nothing.
     */
    public List<V> outOfSight(long now, long limitMs) {
        entries.values().removeIf(entry -> now - entry.seenAt > limitMs);
        List<V> out = new ArrayList<>();
        for (Entry<V> entry : entries.values()) {
            if (entry.seenAt < now) {
                out.add(entry.value);
            }
        }
        return out;
    }
}
