/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.OutputTarget;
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
                    RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                            .withLocation(SkyblockSimplifiedSBS.id("pipeline/wardrobe_light"))
                            .withVertexShader("core/rendertype_lightning")
                            .withFragmentShader("core/rendertype_lightning")
                            .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
                            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                            .withPrimitiveTopology(PrimitiveTopology.QUADS)
                            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                            .build())
            .setOutputTarget(OutputTarget.WEATHER_TARGET).sortOnUpload().createRenderSetup());

    private WardrobeLight() {
    }
}
