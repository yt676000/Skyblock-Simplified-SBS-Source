/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.render;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.util.NumberDisplay;

/**
 * The big entrance of a valuable drop, over the whole screen: a dark beat, a shockwave, then the item growing
 * in a circling headline, with beams, rings, fireworks, lightning, gold and gems. The machines stay visible
 * behind it. Drawn from the time since the win alone. The buttons are drawn above it and keep working.
 *
 * <p>There is one soft flare at the impact and no flicker of the whole screen, for players it could harm.
 */
final class JackpotReveal {

    static final long SHOW_MS = 3_000;
    private static final long IMPACT_MS = 420;
    private static final long FADE_MS = 300;

    private JackpotReveal() {
    }

    /**
     * @param value what the item sells for, or {@code null}
     * @param button top and bottom of the button, which the name keeps clear of
     * @param crazy everything; otherwise without lightning and fireworks, and with fewer coins
     */
    static void render(GuiGraphicsExtractor g, Font font, int w, int h, int level, ItemStack stack, String name,
                       int nameColor, Long value, boolean crazy, int[] button, long since) {
        double show = Math.clamp((SHOW_MS - since) / (double) FADE_MS, 0, 1);
        if (show <= 0) {
            return;
        }
        int cx = w / 2;
        int cy = h * 2 / 5;
        int radius = h / 6;
        long t = since - IMPACT_MS;
        g.fill(0, 0, w, h, (int) (0x78 * Math.min(show, since / 160.0)) << 24 | 0x05020C);
        if (t < 0) {
            // The dark beat: light is drawn in towards the middle.
            double p = 1 + t / (double) IMPACT_MS;
            JackpotLight.draw(g, w, h, cx, cy, radius, crazy, 1, t / (double) IMPACT_MS * JackpotLight.BLAST);
            JackpotLoot.drawIn(g, cx, cy, radius, crazy, p);
            return;
        }
        behindItem(g, w, h, cx, cy, radius, crazy, show, t);
        item(g, stack, cx, cy, radius, show, t);
        inFrontOfItem(g, cx, cy, radius, crazy, show, t);
        confetti(g, w, h, crazy ? 90 : 40, show, t);
        // The one flare.
        Fx.sprite(g, Fx.GLOW, cx, cy, h * 0.9, h * 0.9, 0, 0xFFF2D8, 0.6 * Math.exp(-t / 120.0));
        texts(g, font, w, h, cx, cy, radius, level, name, nameColor, value, button, t, show);
    }

    /** Everything between the darkened screen and the item. */
    private static void behindItem(GuiGraphicsExtractor g, int w, int h, int cx, int cy, int radius, boolean crazy,
                                   double show, long t) {
        JackpotLight.draw(g, w, h, cx, cy, radius, crazy, show, t / 1_000.0);
        if (crazy) {
            lightning(g, w, h, cx, cy, radius, show, t);
            fireworks(g, w, h, show, t);
        }
        JackpotLoot.draw(g, cx, cy, radius, crazy, show, t / 1_000.0);
    }

    private static void item(GuiGraphicsExtractor g, ItemStack stack, int cx, int cy, int radius, double show,
                             long t) {
        // Pops in past its size and settles, then sways.
        double p = Math.min(1, t / 380.0) - 1;
        double pop = 1 + 3.2 * p * p * p + 2.2 * p * p;
        float scale = (float) (radius * (1.3 + 0.9 * Math.min(1, t / 2_300.0)) / 16 * Math.max(0.01, pop) * show * (1 + 0.03 * Math.sin(t / 150.0)));
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, (float) (cy + Math.sin(t / 380.0) * radius * 0.05));
        pose.rotate((float) (Math.sin(t / 420.0) * 0.14));
        pose.scale(scale, scale);
        g.item(stack, -8, -8);
        pose.popMatrix();
    }

    private static void inFrontOfItem(GuiGraphicsExtractor g, int cx, int cy, int radius, boolean crazy, double show,
                                      long t) {
        for (int i = 0; i < (crazy ? 34 : 16); i++) {
            double life = (t / 800.0 + Fx.random(i, 2)) % 1.0;
            double angle = Fx.random(i, 3) * Math.PI * 2 + t / 5_000.0;
            double reach = radius * (0.4 + 2.2 * Fx.random(i, 4)) * (0.85 + 0.3 * life);
            double size = radius * (0.25 + 0.55 * Fx.random(i, 5)) * Math.sin(life * Math.PI);
            Fx.sprite(g, Fx.STAR, cx + Math.cos(angle) * reach, cy + Math.sin(angle) * reach * 0.85, size, size,
                    life * 0.8, i % 3 == 0 ? 0xFFFFFF : Fx.hue(Fx.random(i, 6)), show);
        }
        // A glint that crosses the item now and then.
        double glint = t % 1_100 / 1_100.0;
        if (glint < 0.3) {
            double at = (glint / 0.3 - 0.5) * radius * 1.4;
            Fx.sprite(g, Fx.STAR, cx + at, cy - at * 0.6, radius * 1.3, radius * 1.3, glint * 3, 0xFFFFFF,
                    0.7 * Math.sin(glint / 0.3 * Math.PI) * show);
        }
    }

    /** Thin bolts from the rim to the edge of the screen. Few and local, so nothing flickers as a whole. */
    private static void lightning(GuiGraphicsExtractor g, int w, int h, int cx, int cy, int radius, double show,
                                  long t) {
        for (int bolt = 0; bolt < 6; bolt++) {
            long age = t - 60 - bolt * 210L;
            if (age < 0 || age > 420) {
                continue;
            }
            double strength = (1 - age / 420.0) * show;
            double angle = Fx.random(bolt, 7) * Math.PI * 2;
            double length = Math.max(w, h) * 0.55;
            double x = cx + Math.cos(angle) * radius;
            double y = cy + Math.sin(angle) * radius;
            for (int part = 1; part <= 9; part++) {
                double reach = radius + length * part / 9;
                double side = (Fx.random(bolt * 20 + part, 8) - 0.5) * h * 0.16;
                double nx = cx + Math.cos(angle) * reach - Math.sin(angle) * side;
                double ny = cy + Math.sin(angle) * reach + Math.cos(angle) * side;
                bolt(g, x, y, nx, ny, strength, h);
                if (part % 3 == 0) {
                    double fork = angle + (Fx.random(bolt * 20 + part, 9) - 0.5) * 2.2;
                    bolt(g, x, y, x + Math.cos(fork) * h * 0.13, y + Math.sin(fork) * h * 0.13, strength * 0.6, h);
                }
                x = nx;
                y = ny;
            }
        }
    }

    private static void bolt(GuiGraphicsExtractor g, double x, double y, double nx, double ny, double strength,
                             int h) {
        double length = Math.hypot(nx - x, ny - y) * 1.12;
        double angle = Math.atan2(ny - y, nx - x);
        Fx.sprite(g, Fx.STREAK, (x + nx) / 2, (y + ny) / 2, length, h * 0.06, angle, 0x4C7DFF, strength);
        Fx.sprite(g, Fx.STREAK, (x + nx) / 2, (y + ny) / 2, length, h * 0.018, angle, 0xFFFFFF, strength);
    }

    private static void fireworks(GuiGraphicsExtractor g, int w, int h, double show, long t) {
        for (int shell = 0; shell < 7; shell++) {
            long age = t - 250 - shell * 270L;
            if (age < 0 || age > 1_000) {
                continue;
            }
            double p = age / 1_000.0;
            double x = w * (shell % 2 == 0 ? 0.08 + 0.2 * Fx.random(shell, 10) : 0.72 + 0.2 * Fx.random(shell, 10));
            double y = h * (0.15 + 0.4 * Fx.random(shell, 11));
            int rgb = Fx.hue(Fx.random(shell, 12));
            Fx.sprite(g, Fx.GLOW, x, y, h * 0.5, h * 0.5, 0, rgb, 0.8 * Math.exp(-p * 7) * show);
            double out = h * 0.24 * (1 - Math.exp(-4 * p));
            for (int i = 0; i < 22; i++) {
                double angle = i * Math.PI * 2 / 22;
                double reach = out * (i % 2 == 0 ? 1 : 0.62);
                double px = x + Math.cos(angle) * reach;
                double py = y + Math.sin(angle) * reach + h * 0.12 * p * p;
                Fx.sprite(g, Fx.STREAK, px, py, h * 0.06 * (1 - p), h * 0.014, angle, rgb, (1 - p) * show);
                Fx.sprite(g, Fx.STAR, px, py, h * 0.045, h * 0.045, 0, i % 2 == 0 ? 0xFFFFFF : rgb,
                        (1 - p) * show);
            }
        }
    }

    private static void confetti(GuiGraphicsExtractor g, int w, int h, int count, double show, long t) {
        int alpha = (int) (255 * show) << 24;
        var pose = g.pose();
        for (int i = 0; i < count; i++) {
            double s = (t - 700 * Fx.random(i, 40)) / 1_000.0;
            double y = -10 + h * (0.35 + 0.4 * Fx.random(i, 41)) * s;
            if (s < 0 || y > h) {
                continue;
            }
            pose.pushMatrix();
            pose.translate((float) (w * Fx.random(i, 42) + Math.sin(s * 4 + i) * 9), (float) y);
            pose.rotate((float) (s * 5 * (Fx.random(i, 43) - 0.5) + i));
            float size = (float) (h * (0.004 + 0.006 * Fx.random(i, 44)));
            pose.scale(size, (float) (size * Math.cos(s * 7 + i)));
            g.fill(-1, -1, 1, 1, alpha | Fx.hue(Fx.random(i, 45)));
            pose.popMatrix();
        }
    }

    private static void texts(GuiGraphicsExtractor g, Font font, int w, int h, int cx, int cy, int radius, int level,
                              String name, int nameColor, Long value, int[] button, long t, double show) {
        if (show < 0.3) {
            return;
        }
        headline(g, font, level >= 5 ? "JACKPOT " : "BIG WIN ", cx, cy, radius * 1.6, h / 125f, t);
        if (t < 250) {
            return;
        }
        float scale = Math.min(Math.max(1, h / 185f), (w - 20f) / font.width(name));
        int y = (int) (cy + radius * 1.6 + h / 18.0);
        if (y + 20 * scale > button[0]) {
            y = (int) Math.min(button[1] + 8, h - 22 * scale);
        }
        Fx.sprite(g, Fx.STREAK, cx, y + 4 * scale, font.width(name) * scale * 1.7, 40 * scale, 0, nameColor,
                0.45 * show);
        int half = (int) (font.width(name) * scale / 2) + 6;
        g.fill(cx - half, y - 3, cx + half, (int) (y + (value == null ? 11 : 23) * scale), 0xB0080410);
        text(g, font, name, cx, y, scale, nameColor);
        if (value != null) {
            double count = Math.min(1, (t - 250) / 850.0);
            long shown = (long) (value * (1 - Math.pow(1 - count, 3)));
            float size = scale * (float) (1 + 0.25 * Math.max(0, 1 - Math.abs(t - 1_150) / 130.0));
            text(g, font, NumberDisplay.shorten(shown) + " coins", cx, y + (int) (12 * scale), size, 0xFFFFD24B);
        }
    }

    private static void text(GuiGraphicsExtractor g, Font font, String text, int cx, int y, float scale, int color) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, y);
        pose.scale(scale, scale);
        g.centeredText(font, text, 0, 0, color);
        pose.popMatrix();
    }

    /** The headline, three times around the item: the letters come in one after the other and circle it. */
    private static void headline(GuiGraphicsExtractor g, Font font, String text, int cx, int cy, double radius,
                                 float scale, long t) {
        var pose = g.pose();
        int slots = text.length() * 3;
        for (int i = 0; i < slots; i++) {
            double in = Math.clamp((t - i * 14) / 260.0, 0, 1);
            if (in <= 0) {
                return;
            }
            double turn = i * Math.PI * 2 / slots + t / 1_500.0;
            double reach = radius * (1 + 1.5 * (1 - in) * (1 - in)) + Math.sin(t / 140.0 + i * 0.8) * scale;
            double x = cx + Math.sin(turn) * reach;
            double y = cy - Math.cos(turn) * reach;
            int rgb = Fx.hue(i * 3.0 / slots - t / 1_200.0);
            char letter = text.charAt(i % text.length());
            if (letter == ' ') {
                Fx.sprite(g, Fx.STAR, x, y, 15 * scale, 15 * scale, turn, 0xFFFFFF, in);
                continue;
            }
            Fx.sprite(g, Fx.GLOW, x, y, 18 * scale, 18 * scale, 0, rgb, 0.45 * in);
            String shown = String.valueOf(letter);
            pose.pushMatrix();
            pose.translate((float) x, (float) y);
            pose.rotate((float) turn);
            pose.scale(scale, scale);
            g.text(font, shown, -font.width(shown) / 2, -4, 0xFF606060 | rgb, true);
            pose.popMatrix();
        }
    }
}
