/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Tells an item the player already owned from a new one, by the instance uuid SkyBlock puts on every
 * unstackable item: tools, weapons, pets, accessories.
 *
 * <p>The inventory diff only sees that a count grew. For a tool that vanished from its slot for a
 * moment and came back, that looks exactly like a drop. Its uuid is the same as before, which a real
 * drop's never is.
 *
 * <p>Stackable items have no uuid and are left to the caller's own rules. They cannot be handled here:
 * a fish that went into a sack and the next fish caught are indistinguishable from one fish returning.
 *
 * <p>Free of Minecraft so the rule can be tested. Client thread only.
 */
final class CarriedItems {

    /** Upper bound on remembered uuids; the ones not seen for longest are forgotten first. */
    static final int MAX_REMEMBERED = 4096;

    private final Map<String, Boolean> known = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > MAX_REMEMBERED;
        }
    };
    /** Uuids in the inventory at this scan and at the one before; swapped, never reallocated. */
    private Set<String> present = new HashSet<>();
    private Set<String> previous = new HashSet<>();
    private final Map<String, Integer> returned = new HashMap<>();

    /** Starts a pass over the whole inventory. Every carried stack must follow through {@link #see}. */
    void beginScan() {
        Set<String> last = present;
        present = previous;
        previous = last;
        present.clear();
        returned.clear();
    }

    /** One stack of the current pass; {@code uuid} is null for a stackable item. */
    void see(String itemId, String uuid) {
        if (uuid == null) {
            return;
        }
        boolean carriedBefore = known.put(uuid, Boolean.TRUE) != null;
        if (present.add(uuid) && carriedBefore && !previous.contains(uuid)) {
            returned.merge(itemId, 1, Integer::sum);
        }
    }

    /** How many items of this id came back in the current pass after having been away. */
    int returned(String itemId) {
        return returned.getOrDefault(itemId, 0);
    }
}
