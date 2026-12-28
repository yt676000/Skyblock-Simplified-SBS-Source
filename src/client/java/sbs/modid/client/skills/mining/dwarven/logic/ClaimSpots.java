/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.mining.dwarven.logic;

import net.minecraft.core.BlockPos;
import sbs.modid.client.helper.npc.SkyblockNpcs;

import java.util.Collection;

/** Where a finished commission is handed in: the island's Emissaries, and the King. */
public final class ClaimSpots {

    /** Another one has to be this much closer before the marker moves, so it does not flip midway. */
    private static final double SWITCH_GAIN = 10.0;

    private ClaimSpots() {
    }

    static boolean claims(SkyblockNpcs.Npc npc, String island) {
        return npc.island().equalsIgnoreCase(island)
                && (npc.name().startsWith("Emissary ") || npc.name().equals("King"));
    }

    /** The nearest claim NPC in a straight line, keeping {@code current} while it is about as near. */
    static SkyblockNpcs.Npc nearest(Collection<SkyblockNpcs.Npc> npcs, String island, BlockPos from,
                                    SkyblockNpcs.Npc current) {
        SkyblockNpcs.Npc best = null;
        double bestDistance = Double.MAX_VALUE;
        for (SkyblockNpcs.Npc npc : npcs) {
            if (!claims(npc, island)) {
                continue;
            }
            double distance = distance(npc, from);
            if (distance < bestDistance) {
                best = npc;
                bestDistance = distance;
            }
        }
        if (best != null && current != null && claims(current, island)
                && distance(current, from) - bestDistance < SWITCH_GAIN) {
            return current;
        }
        return best;
    }

    private static double distance(SkyblockNpcs.Npc npc, BlockPos from) {
        return Math.sqrt(from.distToCenterSqr(npc.x(), npc.y() + 0.5, npc.z()));
    }
}
