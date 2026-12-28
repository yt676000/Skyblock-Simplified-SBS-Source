/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.visual.logic;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The order in which the block effects get a quad of Fabric's renderer interface: the ones bound to a
 * place get first refusal and each says whether it claimed the quad, then Dark Mode darkens whatever is
 * left. So in The End and in The Mist their own look wins, everywhere else the world-wide setting applies.
 * A future effect of this kind joins the chain here, above the fallback. Runs on the chunk workers.
 */
public final class BlockShading {

    private BlockShading() {
    }

    public static void shade(BlockState state, BlockGetter level, BlockPos pos, MutableQuadView quad) {
        if (!EndVisuals.shade(state, level, pos, quad) && !MistVisuals.shade(state, level, pos, quad)) {
            DarkMode.shade(state, level, pos, quad);
        }
    }

    /** Whether any of them could change a quad now. */
    static boolean active() {
        return EndVisuals.active() || MistVisuals.shadesBlocks() || DarkMode.shadesBlocks();
    }
}
