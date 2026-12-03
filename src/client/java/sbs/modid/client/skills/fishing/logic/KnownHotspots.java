/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import java.util.ArrayList;
import java.util.List;

/**
 * Every fishing hotspot seen in this lobby, with its buff, for the hotspot markers.
 *
 * <p>Fed one scan at a time with the {@code HOTSPOT} labels currently loaded. A hotspot is forgotten
 * when its label is missing while the player is within {@link HotspotGoneWatch#LOADED_RADIUS} of it -
 * close enough that the label would be loaded, so it despawned - or when it has not been seen for
 * {@link #MAX_UNSEEN_MS}: far away, a missing label may only be out of range, and hotspots do not last
 * that long. A world change is {@link #reset}.
 *
 * <p>Pure state, no game access; the caller passes positions and the clock.
 */
public final class KnownHotspots {

    /** Two labels this close (blocks, horizontal) are the same hotspot. */
    static final double SAME_RADIUS = 1.5;

    /** Forget a hotspot that has not been seen for this long (ms). */
    static final long MAX_UNSEEN_MS = 10 * 60_000L;

    /** Most hotspots kept; the oldest-seen one goes first. */
    static final int MAX_HOTSPOTS = 32;

    /** A label in one scan: block position and the buff text below it ({@code null} when none). */
    public record Seen(int x, int y, int z, String buff) {
    }

    /** One known hotspot. */
    public record Hotspot(int x, int y, int z, String buff, long firstSeen, long lastSeen) {
        double distSq(double px, double pz) {
            double dx = x + 0.5 - px;
            double dz = z + 0.5 - pz;
            return dx * dx + dz * dz;
        }
    }

    private final List<Hotspot> hotspots = new ArrayList<>();
    private final List<Hotspot> added = new ArrayList<>();
    private int revision;

    /** The hotspots, in the order first seen. */
    public List<Hotspot> all() {
        return List.copyOf(hotspots);
    }

    /** Hotspots that were new in the last {@link #onScan}, for the log. */
    public List<Hotspot> addedLastScan() {
        return List.copyOf(added);
    }

    /** Bumped on every change that the markers show: position, buff, added, removed. */
    public int revision() {
        return revision;
    }

    /**
     * One scan.
     *
     * @param seen  the labels loaded right now
     * @param px    player x
     * @param pz    player z
     * @param now   clock (ms)
     * @return true when the set or a buff changed
     */
    public boolean onScan(List<Seen> seen, double px, double pz, long now) {
        added.clear();
        boolean changed = false;
        boolean[] matched = new boolean[hotspots.size()];
        for (Seen label : seen) {
            int index = indexNear(label.x() + 0.5, label.z() + 0.5);
            if (index < 0) {
                Hotspot fresh = new Hotspot(label.x(), label.y(), label.z(), clean(label.buff()), now, now);
                hotspots.add(fresh);
                added.add(fresh);
                changed = true;
                continue;
            }
            if (index < matched.length) {
                matched[index] = true;
            }
            Hotspot old = hotspots.get(index);
            String buff = label.buff() == null ? old.buff() : clean(label.buff());
            boolean buffChanged = buff == null ? old.buff() != null : !buff.equals(old.buff());
            hotspots.set(index, new Hotspot(old.x(), old.y(), old.z(), buff, old.firstSeen(), now));
            changed |= buffChanged;
        }
        double loaded = HotspotGoneWatch.LOADED_RADIUS * HotspotGoneWatch.LOADED_RADIUS;
        for (int i = matched.length - 1; i >= 0; i--) {
            if (matched[i]) {
                continue;
            }
            Hotspot h = hotspots.get(i);
            if (h.distSq(px, pz) <= loaded || now - h.lastSeen() > MAX_UNSEEN_MS) {
                hotspots.remove(i);
                changed = true;
            }
        }
        while (hotspots.size() > MAX_HOTSPOTS) {
            int oldest = 0;
            for (int i = 1; i < hotspots.size(); i++) {
                if (hotspots.get(i).lastSeen() < hotspots.get(oldest).lastSeen()) {
                    oldest = i;
                }
            }
            hotspots.remove(oldest);
            changed = true;
        }
        if (changed) {
            revision++;
        }
        return changed;
    }

    private int indexNear(double x, double z) {
        for (int i = 0; i < hotspots.size(); i++) {
            if (hotspots.get(i).distSq(x, z) <= SAME_RADIUS * SAME_RADIUS) {
                return i;
            }
        }
        return -1;
    }

    private static String clean(String buff) {
        if (buff == null) {
            return null;
        }
        String trimmed = buff.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public void reset() {
        if (!hotspots.isEmpty()) {
            revision++;
        }
        hotspots.clear();
        added.clear();
    }
}
