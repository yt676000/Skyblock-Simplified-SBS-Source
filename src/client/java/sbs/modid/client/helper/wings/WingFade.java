/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import sbs.modid.SkyblockSimplifiedSBS;

import java.util.function.Function;

/**
 * The wings' opacity. What is left of a faded surface are whole pixels in a fine even pattern on the screen, not a blend:
 * parts that overlap never add up to darker ones, nothing has to be sorted, and water and glass behind the wings are still
 * drawn, because the depth of the missing pixels stays free. Light that is see-through anyway just gets weaker.
 */
final class WingFade {

    /** In menus the wings stay visible at least this far, or nobody could tell what they are choosing. */
    private static final float LEAST_IN_MENU = 0.25f;

    private static final Function<Identifier, RenderType> CULLED = types("wings_faded", true);
    private static final Function<Identifier, RenderType> BOTH_SIDES = types("wings_faded_both_sides", false);

    private WingFade() {
    }

    static float inMenu(float opacity) {
        return Math.max(LEAST_IN_MENU, opacity);
    }

    /** 0..255 of a colour. A pulse may ask for more than there is, and what is too much must not run over into nothing. */
    static int alpha(float opacity, int of) {
        return Math.clamp(Math.round(opacity * of), 0, 255);
    }

    /** Stands for the solid and the cut-out types; the alpha of a vertex says how many of its pixels stay. */
    static RenderType culled(Identifier texture) {
        return CULLED.apply(texture);
    }

    /** The same for sheets that are seen from both sides. */
    static RenderType bothSides(Identifier texture) {
        return BOTH_SIDES.apply(texture);
    }

    private static Function<Identifier, RenderType> types(String name, boolean cull) {
        // 26.4 has no entity snippet any more: this is what RenderPipelines.entity puts together for a lit, solid model.
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.FOG)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withBindGroupLayout(BindGroupLayouts.LIGHTING)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
                .withVertexShader("core/entity")
                .withVertexBinding(0, DefaultVertexFormat.ENTITY)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(DepthStencilState.DEFAULT)
                .withLocation(SkyblockSimplifiedSBS.id("pipeline/" + name))
                .withFragmentShader(SkyblockSimplifiedSBS.id("core/wings_faded"))
                .withShaderDefine("NO_OVERLAY")
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withCull(cull);
        if (!cull) {
            builder.withShaderDefine("PER_FACE_LIGHTING");
        }
        RenderPipeline pipeline = builder.build();
        return Util.memoize(texture -> RenderType.create(name,
                RenderSetup.nonOitBuilder(pipeline).withTexture("Sampler0", texture).useLightmap().createRenderSetup()));
    }
}
