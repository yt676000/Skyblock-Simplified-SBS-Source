/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.casing.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import sbs.modid.SkyblockSimplifiedSBS;

/**
 * The light behind the jackpot's item: cloud, beams, shock waves and rim, worked out by the graphics card for every pixel
 * (jackpot_light.fsh). It costs one quad and nothing while no jackpot runs. The formulas come from a Blender scene that
 * was made first to settle the look.
 *
 * <p>A card that cannot keep up gets a version with a fifth of the work for the rest of the session.
 */
final class JackpotLight {

    /** Seconds in the shader's time line from its start to the blast. */
    static final double BLAST = 0.45;
    /** The time that the 16 bits in the vertex colour stand for. */
    private static final double TIME = 4.0;

    private static final Identifier NOISE = SkyblockSimplifiedSBS.id("textures/gui/caseopening/jackpot_noise.png");
    private static final GuiPipeline FULL = pipeline("jackpot_light", false);
    private static final GuiPipeline SIMPLE = pipeline("jackpot_light_simple", true);

    /** Frames longer than this count against the card. */
    private static final long SLOW_NANOS = 28_000_000;
    /** A longer gap is not one slow frame but a pause between two shows. */
    private static final long PAUSE_NANOS = 400_000_000;
    private static final int SLOW_FRAMES = 12;

    private static boolean warm;
    private static boolean weak;
    private static int slow;
    private static long last;

    private JackpotLight() {
    }

    private static GuiPipeline pipeline(String name, boolean simple) {
        RenderPipeline.Builder builder = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withVertexShader("core/position_tex_color")
                .withLocation(SkyblockSimplifiedSBS.id("pipeline/" + name))
                .withFragmentShader(SkyblockSimplifiedSBS.id("core/jackpot_light"))
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA));
        if (simple) {
            builder.withShaderDefine("SIMPLE");
        }
        RenderPipeline built = builder.build();
        return GuiPipeline.of(() -> built);
    }

    /** Draws one dark pixel of each kind once, so that the card builds the shader before the blast and not during it. */
    static void warmUp(GuiGraphicsExtractor g) {
        if (!warm) {
            warm = true;
            quad(g, FULL, 1, 1, 0, 0, 1, 0, 0);
            quad(g, SIMPLE, 1, 1, 0, 0, 1, 0, 0);
        }
    }

    /**
     * @param radius of the item's circle; the rim is drawn a little outside of it
     * @param full false for the version with less work
     * @param strength 0 to 1
     * @param seconds since the blast, negative while the light is drawn in, down to -{@link #BLAST}
     */
    static void draw(GuiGraphicsExtractor g, int w, int h, int cx, int cy, int radius, boolean full, double strength,
                     double seconds) {
        watch(System.nanoTime());
        quad(g, full && !weak ? FULL : SIMPLE, w, h, cx, cy, radius, strength, seconds + BLAST);
    }

    private static void quad(GuiGraphicsExtractor g, GuiPipeline pipeline, int w, int h, int cx, int cy, int radius,
                             double strength, double time) {
        // The place in the picture is counted from the item, in circles: that is what the shader works with.
        g.blit(pipeline, NOISE, 0, 0, -cx, -cy, w, h, w, h, radius, radius, color(strength, time));
    }

    /** Time and strength as a colour, which every version of the game hands to the shader in the same way. */
    static int color(double strength, double time) {
        int bits = (int) Math.round(Math.clamp(time / TIME, 0, 1) * 65_535);
        return 0xFF000000 | bits >> 8 << 16 | (bits & 0xFF) << 8 | (int) Math.round(Math.clamp(strength, 0, 1) * 255);
    }

    private static void watch(long now) {
        long gap = now - last;
        last = now;
        slow = slowFrames(slow, gap);
        weak |= slow >= SLOW_FRAMES;
    }

    static int slowFrames(int before, long gap) {
        if (gap > PAUSE_NANOS) {
            return 0;
        }
        return gap > SLOW_NANOS ? before + 1 : Math.max(0, before - 1);
    }
}
