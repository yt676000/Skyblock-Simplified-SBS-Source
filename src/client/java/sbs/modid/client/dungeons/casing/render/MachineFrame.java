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
 * A machine's cabinet: a thick frame built from the block its chest is named after, with light bulbs
 * running around it. The textures are the game's own, read from the loaded resource packs.
 */
final class MachineFrame {

    private static final int TEXTURE = 16;
    private static final int BULB_STEP = 9;

    private MachineFrame() {
    }

    static Identifier block(String name) {
        return Identifier.withDefaultNamespace("textures/block/" + name + ".png");
    }

    /** What a cabinet is built from; {@code glint} for the ones that sparkle. */
    record Material(Identifier side, Identifier corner, int color, boolean glint) {
        static Material of(String side, String corner, int color, boolean glint) {
            return new Material(block(side), block(corner), color, glint);
        }
    }

    /** @param lights bulb speed: 0 none, 1 idle, 2 spinning, 3 won, 4 lost: they go out one after the other
     * @param since  time since the reels have stopped */
    static void draw(GuiGraphicsExtractor g, Material material, int x, int y, int w, int h, int thick, int tint,
                     int lights, long since, long now) {
        // Drop shadow, then the inside.
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x80000000);
        g.fill(x + thick, y + thick, x + w - thick, y + h - thick, 0xFF12121A);
        g.fillGradient(x + thick, y + thick, x + w - thick, y + h - thick,
                0x50000000 | material.color() & 0xFFFFFF, 0x10000000 | material.color() & 0xFFFFFF);

        tile(g, material.side(), x, y, w, thick, tint);
        tile(g, material.side(), x, y + h - thick, w, thick, tint);
        tile(g, material.side(), x, y + thick, thick, h - thick * 2, tint);
        tile(g, material.side(), x + w - thick, y + thick, thick, h - thick * 2, tint);
        bevel(g, x, y, w, h, 0x90FFFFFF, 0xA0000000);
        bevel(g, x + thick - 1, y + thick - 1, w - thick * 2 + 2, h - thick * 2 + 2, 0xA0000000, 0x70FFFFFF);

        int stud = thick + 3;
        stud(g, material.corner(), x - 1, y - 1, stud, tint);
        stud(g, material.corner(), x + w - stud + 1, y - 1, stud, tint);
        stud(g, material.corner(), x - 1, y + h - stud + 1, stud, tint);
        stud(g, material.corner(), x + w - stud + 1, y + h - stud + 1, stud, tint);

        if (lights > 0) {
            if (lights < 4) {
                shine(g, x, y, w, h, thick, now);
            }
            bulbs(g, x + thick / 2, y + thick / 2, w - thick, h - thick, lights, since, now);
            if (material.glint() && lights < 4) {
                twinkles(g, x, y, w, h, thick, now);
            }
        }
    }

    /** Fills a rectangle with a block texture, one texel per pixel. */
    static void tile(GuiGraphicsExtractor g, Identifier texture, int x, int y, int w, int h, int tint) {
        for (int dx = 0; dx < w; dx += TEXTURE) {
            for (int dy = 0; dy < h; dy += TEXTURE) {
                int tw = Math.min(TEXTURE, w - dx);
                int th = Math.min(TEXTURE, h - dy);
                g.blit(RenderPipelines.GUI_TEXTURED, texture, x + dx, y + dy, 0F, 0F, tw, th, tw, th,
                        TEXTURE, TEXTURE, tint);
            }
        }
    }

    private static void stud(GuiGraphicsExtractor g, Identifier texture, int x, int y, int size, int tint) {
        g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0F, 0F, size, size, TEXTURE, TEXTURE,
                TEXTURE, TEXTURE, tint);
        bevel(g, x, y, size, size, 0xA0FFFFFF, 0xC0000000);
    }

    static void bevel(GuiGraphicsExtractor g, int x, int y, int w, int h, int light, int dark) {
        g.fill(x, y, x + w, y + 1, light);
        g.fill(x, y + 1, x + 1, y + h, light);
        g.fill(x, y + h - 1, x + w, y + h, dark);
        g.fill(x + w - 1, y, x + w, y + h - 1, dark);
    }

    /** A band of light that runs over the frame from left to right. */
    private static void shine(GuiGraphicsExtractor g, int x, int y, int w, int h, int thick, long now) {
        int at = (int) (now / 6 % (w * 3L));
        for (int i = 0; i < 6; i++) {
            int px = at - i * 2;
            if (px < 0 || px + 2 > w) {
                continue;
            }
            int color = (i == 2 || i == 3 ? 0x90 : 0x40) << 24 | 0xFFFFFF;
            g.fill(x + px, y, x + px + 2, y + thick, color);
            g.fill(x + px, y + h - thick, x + px + 2, y + h, color);
        }
    }

    private static void bulbs(GuiGraphicsExtractor g, int x, int y, int w, int h, int lights, long since,
                              long now) {
        int perimeter = 2 * (w + h);
        int count = perimeter / BULB_STEP;
        long phase = now / (lights == 1 ? 260 : 70);
        for (int i = 0; i < count; i++) {
            int along = i * perimeter / count;
            int bx = along < w ? along : along < w + h ? w : along < 2 * w + h ? 2 * w + h - along : 0;
            int by = along < w ? 0 : along < w + h ? along - w : along < 2 * w + h ? h : perimeter - along;
            boolean on = lights == 4
                    ? i * WinEffects.LOST_MS / count > since && Math.floorMod(i * 7 + since / 60, 4) != 0
                    : Math.floorMod(i - phase, 3) == 0;
            int rgb = lights == 3 ? Chroma.hsvToRgb((i / (float) count + now % 1_500 / 1_500f) % 1f) : 0xFFE27A;
            if (on) {
                g.fill(x + bx - 2, y + by - 2, x + bx + 3, y + by + 3, 0x50000000 | rgb);
            }
            g.fill(x + bx - 1, y + by - 1, x + bx + 2, y + by + 2, on ? 0xFF000000 | rgb : 0xFF4A3A20);
            if (on) {
                g.fill(x + bx, y + by, x + bx + 1, y + by + 1, 0xFFFFFFFF);
            }
        }
    }

    private static void twinkles(GuiGraphicsExtractor g, int x, int y, int w, int h, int thick, long now) {
        for (int i = 0; i < 6; i++) {
            long shifted = now + i * 230L;
            long round = shifted / 900;
            double life = shifted % 900 / 900.0;
            int seed = (int) Math.floorMod(round * 7_919 + i * 104_729L, 10_007);
            int along = seed % Math.max(1, w);
            int down = seed / 7 % Math.max(1, h);
            int px = i % 2 == 0 ? x + along : i % 4 == 1 ? x + thick / 2 : x + w - thick / 2;
            int py = i % 2 == 0 ? (i % 4 == 0 ? y + thick / 2 : y + h - thick / 2) : y + down;
            sparkle(g, px, py, (int) Math.round(Math.sin(life * Math.PI) * 4), 0xFFFFFF);
        }
    }

    /** A four-pointed star. */
    static void sparkle(GuiGraphicsExtractor g, int x, int y, int size, int rgb) {
        if (size <= 0) {
            return;
        }
        g.fill(x - size, y, x + size + 1, y + 1, 0xB0000000 | rgb);
        g.fill(x, y - size, x + 1, y + size + 1, 0xB0000000 | rgb);
        g.fill(x, y, x + 1, y + 1, 0xFFFFFFFF);
    }
}
