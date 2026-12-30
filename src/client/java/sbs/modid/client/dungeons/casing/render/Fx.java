/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import sbs.modid.client.helper.visual.render.Chroma;

/**
 * Smooth pictures for the case opening's effects. They are drawn at the screen's real pixels, not in GUI
 * pixels, and need no shader of their own.
 *
 * <p>The light ones ({@link #GLOW}, {@link #RING}, {@link #STAR}, {@link #BEAM}, {@link #STREAK}) add to
 * what is behind them; {@link #BUTTON} and {@link #DRUM} cover it.
 */
final class Fx {

    static final Identifier GLOW = texture("glow");
    static final Identifier RING = texture("ring");
    static final Identifier STAR = texture("star");
    /** A ray from the left edge to the right, widening and fading. */
    static final Identifier BEAM = texture("beam");
    /** A soft line. */
    static final Identifier STREAK = texture("streak");
    static final Identifier BUTTON = texture("button");
    /** The shading of a cylinder lying on its side. */
    static final Identifier DRUM = texture("drum");

    private Fx() {
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("skyblock-simplified-sbs",
                "textures/gui/caseopening/" + name + ".png");
    }

    static void sprite(GuiGraphicsExtractor g, Identifier texture, double cx, double cy, double w, double h,
                       double angle, int rgb, double strength) {
        place(g, texture, cx, cy, -0.5f, w, h, angle, rgb, strength);
    }

    /** From a point outwards in a direction. */
    static void ray(GuiGraphicsExtractor g, Identifier texture, double x, double y, double length, double width,
                    double angle, int rgb, double strength) {
        place(g, texture, x, y, 0f, length, width, angle, rgb, strength);
    }

    private static void place(GuiGraphicsExtractor g, Identifier texture, double x, double y, float from, double w,
                              double h, double angle, int rgb, double strength) {
        double s = Math.clamp(strength, 0, 1);
        if (s < 0.01 || w < 0.1 || h < 0.1) {
            return;
        }
        // The pictures carry their colour multiplied by their alpha, so fading dims the colour too.
        int color = (int) (255 * s) << 24 | (int) ((rgb >> 16 & 255) * s) << 16
                | (int) ((rgb >> 8 & 255) * s) << 8 | (int) ((rgb & 255) * s);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) x, (float) y);
        pose.rotate((float) angle);
        pose.scale((float) w, (float) h);
        pose.translate(from, -0.5f);
        g.blit(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA, texture, 0, 0, 0F, 0F, 1, 1, 1, 1, 1, 1, color);
        pose.popMatrix();
    }

    static int hue(double position) {
        return Chroma.hsvToRgb((float) (position - Math.floor(position))) & 0xFFFFFF;
    }

    /** A number between 0 and 1 that is always the same for the same input. */
    static double random(int index, int salt) {
        double v = Math.sin(index * 127.1 + salt * 311.7) * 43_758.5453;
        return v - Math.floor(v);
    }
}
