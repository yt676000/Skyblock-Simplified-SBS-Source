/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.relics.model;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** One relic of the Spider's Den as the data file has it. A mutable POJO because Gson fills it. */
public final class SpiderRelic {

    /** The wiki's number, 1 to 28. The key a player's record uses, so it never changes. */
    public int number;
    public int x;
    public int y;
    public int z;
    /** How to reach it, in our own words. */
    public String hint = "";
    /** Where the way into its room is, as x, y, z, or {@code null}. */
    public int[] entrance;
    /** What it takes to get in, or empty when you can walk. */
    public String needs = "";

    public Vec3 centre() {
        return new Vec3(x + 0.5, y + 0.5, z + 0.5);
    }

    public BlockPos pos() {
        return new BlockPos(x, y, z);
    }

    public boolean hasEntrance() {
        return entrance != null && entrance.length == 3;
    }

    public Vec3 entranceCentre() {
        return new Vec3(entrance[0] + 0.5, entrance[1] + 0.5, entrance[2] + 0.5);
    }
}
