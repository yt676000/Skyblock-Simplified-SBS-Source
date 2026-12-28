/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.mining.dwarven.logic;

import net.minecraft.core.BlockPos;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Puzzler's daily puzzle: ten arrows walked across the floor in front of him, ending on the
 * block to break. Sources and status: docs/features/dwarven-helpers.md.
 */
public final class PuzzlerArrows {

    private static final Pattern LINE = Pattern.compile("^\\[NPC] Puzzler: ([▲▼◀▶]{10})$");
    /** The floor block under the Puzzler, where the arrows start. */
    static final BlockPos START = new BlockPos(181, 195, 135);

    private PuzzlerArrows() {
    }

    /** The block to break, or {@code null} when the line (without colour codes) is not the puzzle. */
    static BlockPos solve(String plain) {
        Matcher matcher = LINE.matcher(plain.trim());
        if (!matcher.matches()) {
            return null;
        }
        int x = START.getX();
        int z = START.getZ();
        for (char arrow : matcher.group(1).toCharArray()) {
            switch (arrow) {
                case '▲' -> z++;
                case '▼' -> z--;
                case '◀' -> x++;
                default -> x--;   // ▶, the only one the pattern leaves
            }
        }
        return new BlockPos(x, START.getY(), z);
    }
}
