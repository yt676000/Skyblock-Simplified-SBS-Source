/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import sbs.modid.SkyblockSimplifiedSBS;

/**
 * Minecraft's type for lightning, except that it leaves the depth alone. The game draws nether portals, water and stained
 * glass after the players: where light has written its depth they are missing behind it, and the sky shows there instead.
 */
final class WardrobeLight {

    /** Added to what is behind it; colours only, no texture. */
    static final RenderType TYPE = RenderType.create("wardrobe_light", RenderSetup.builder(
                    RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET)
                            .withLocation(SkyblockSimplifiedSBS.id("pipeline/wardrobe_light"))
                            .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
                            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                            .build())
            .setOitPipelines(RenderPipelines.OIT_LIGHTNING).sortOnUpload().createRenderSetup());

    private WardrobeLight() {
    }
}
