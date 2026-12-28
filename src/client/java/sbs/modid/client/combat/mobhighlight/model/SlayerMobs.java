/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.mobhighlight.model;

import sbs.modid.client.combat.carry.model.SlayerBoss;
import sbs.modid.client.combat.slayer.model.SlayerData;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The mob names behind Mob Highlight's slayer switches. The names are the ones the Slayer module
 * recognises, so the two never disagree about what a slayer's mobs are called.
 */
public final class SlayerMobs {

    private SlayerMobs() {
    }

    /**
     * Every name to box for the switched-on slayers: the boss, its renamed top tier, and with
     * {@code minibosses} its minibosses too.
     *
     * @param slayers {@link SlayerBoss} constant names; one this build does not know is ignored
     */
    public static Set<String> names(Set<String> slayers, boolean minibosses) {
        Set<String> names = new LinkedHashSet<>();
        for (SlayerBoss boss : SlayerBoss.values()) {
            if (!slayers.contains(boss.name())) {
                continue;
            }
            names.add(boss.displayName());
            names.addAll(List.of(boss.altNames()));
            if (minibosses) {
                names.addAll(SlayerData.MINIBOSSES.getOrDefault(boss, List.of()));
            }
        }
        return names;
    }
}
