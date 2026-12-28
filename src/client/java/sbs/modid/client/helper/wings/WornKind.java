/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

/** What can be worn on the back, the tail bone and the head. The names are saved in the config: never rename one. */
public enum WornKind {
    ENERGY_SWORD("Energy Sword", "energy_sword", Slot.BACK),
    JETPACK("Jetpack", "jetpack", Slot.BACK),
    DRAGON_TAIL("Dragon Tail", "dragon_tail", Slot.TAIL),
    HORNS("Demon Horns", "horns", Slot.HEAD),
    HALO("Halo", "halo", Slot.HEAD);

    /** One thing fits in each. */
    public enum Slot { BACK, TAIL, HEAD }

    private final String label;
    final String model;
    final Slot slot;

    WornKind(String label, String model, Slot slot) {
        this.label = label;
        this.model = model;
        this.slot = slot;
    }

    public String label() {
        return label;
    }

    public Slot slot() {
        return slot;
    }

    /** What the slot offers, the default first. */
    public static WornKind[] of(Slot slot) {
        return java.util.Arrays.stream(values()).filter(kind -> kind.slot == slot).toArray(WornKind[]::new);
    }
}
