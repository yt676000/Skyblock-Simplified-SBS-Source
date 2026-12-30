/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.casing.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Coins, gems and sparks that the jackpot throws out of the item. The coins and gems are the game's own items, so a
 * texture pack changes them too. Every place follows from the time alone, nothing has to be updated or cleaned up.
 *
 * <p>Lengths are in the units of the light: the item's circle has a radius of {@link #UNIT}, the screen is about 10 high.
 */
final class JackpotLoot {

    private static final double UNIT = 1.64;
    /** How far the eye is away; things that come closer look larger. */
    private static final double EYE = 14;
    /** This far around the item nothing flies, or it would cover the headline. */
    static final double ROOM = 3.9;
    private static final double GROW = 0.06;

    private static final int[] SPARKS = {0xFFB45E, 0xFFE9B8, 0xD9A0FF, 0x9FE4FF, 0xFF95D8};

    private JackpotLoot() {
    }

    /** @param seconds since the blast */
    static void draw(GuiGraphicsExtractor g, int cx, int cy, int radius, boolean crazy, double show, double seconds) {
        double unit = radius / UNIT;
        sparks(g, cx, cy, unit, crazy ? 110 : 40, show, seconds);
        for (int i = 0; i < (crazy ? 130 : 50); i++) {
            double age = seconds - 0.2 * Fx.random(i, 60);
            if (age <= 0) {
                continue;
            }
            double angle = Fx.random(i, 61) * Math.PI * 2;
            double near = Fx.random(i, 62) * 1.25 - 0.75;
            double flat = Math.sqrt(1 - near * near);
            double drag = 1.2 + Fx.random(i, 63);
            double way = (1 - Math.exp(-drag * age)) / drag;
            double out = 0.4 + (9 + 16 * Fx.random(i, 64)) * way;
            double fall = 3.5 * way - (7 + 3 * Fx.random(i, 65)) * (age - way) / drag;
            piece(g, i, cx, cy, unit, Math.cos(angle) * flat * out, Math.sin(angle) * flat * out + fall, near * out,
                    age, show);
        }
        for (int i = 200; i < (crazy ? 250 : 220); i++) {
            double age = seconds - 0.5 - 1.3 * Fx.random(i, 60);
            if (age <= 0) {
                continue;
            }
            double side = (i % 2 == 0 ? 1 : -1) * (3.6 + 6.5 * Fx.random(i, 61));
            piece(g, i, cx, cy, unit, side, 6.5 - (3.5 + 3 * Fx.random(i, 62)) * age - 2 * age * age,
                    5 * Fx.random(i, 63) - 3, age, show);
        }
    }

    private static void piece(GuiGraphicsExtractor g, int i, int cx, int cy, double unit, double x, double y,
                              double depth, double age, double show) {
        double closer = EYE / (EYE + Math.max(depth, -8.5));
        double push = around(x * closer, y * closer, age);
        double px = cx + x * closer * push * unit;
        double py = cy - y * closer * push * unit;
        double size = (0.8 + 0.6 * Fx.random(i, 66)) * closer * unit * Math.min(1, age / GROW) * show;
        if (size < 1 || px < -size || py < -size || px > g.guiWidth() + size || py > g.guiHeight() + size) {
            return;
        }
        // Turning around its upright axis: seen from the front it gets narrow and wide again.
        double turn = Math.cos(age * (2 + 6 * Fx.random(i, 67)) + i);
        float scale = (float) (size / 16);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) px, (float) py);
        pose.rotate((float) (0.6 * Math.sin(i) + 0.5 * age * Math.cos(i * 2.3)));
        pose.scale(scale * (float) Math.max(0.3, Math.abs(turn)), scale);
        g.item(CaseIcons.treasure(i), -8, -8);
        pose.popMatrix();
    }

    /** By how much a place moves outwards, so that the middle stays free. */
    static double around(double x, double y, double age) {
        double room = ROOM * Math.min(1, age / 0.25);
        double reach = Math.max(1e-3, Math.hypot(x, y));
        return Math.hypot(reach, room) / reach;
    }

    private static void sparks(GuiGraphicsExtractor g, int cx, int cy, double unit, int count, double show,
                               double seconds) {
        for (int i = 0; i < count; i++) {
            double age = seconds - (i % 3 == 0 ? 1.5 * Fx.random(i, 70) : 0.1 * Fx.random(i, 70));
            double life = 0.4 + 0.7 * Fx.random(i, 71);
            if (age <= 0 || age >= life) {
                continue;
            }
            double angle = Fx.random(i, 72) * Math.PI * 2;
            double drag = 1.8 + 1.6 * Fx.random(i, 73);
            double speed = 9 + 22 * Fx.random(i, 74);
            double reach = 1.9 + speed * (1 - Math.exp(-drag * age)) / drag;
            streak(g, i, cx, cy, unit, angle, reach, angle, 0.25 + speed * Math.exp(-drag * age) * 0.05,
                    (1 - age / life) * show);
        }
    }

    /**
     * Before the blast: sparks are sucked into the middle on a spiral.
     *
     * @param progress 0 to 1
     */
    static void drawIn(GuiGraphicsExtractor g, int cx, int cy, int radius, boolean crazy, double progress) {
        for (int i = 0; i < (crazy ? 130 : 50); i++) {
            double first = 0.4 * Fx.random(i, 80);
            double x = (progress - first) / (1 - first);
            if (x <= 0 || x >= 1) {
                continue;
            }
            double from = 6 + 6 * Fx.random(i, 81);
            double reach = from * (1 - Math.pow(x, 2.2));
            double angle = Fx.random(i, 82) * Math.PI * 2 + 1.9 * Math.pow(x, 1.5);
            // Where it goes next: inwards, and around.
            double in = -from * 2.2 * Math.pow(x, 1.2);
            double round = reach * 1.9 * 1.5 * Math.sqrt(x);
            streak(g, i, cx, cy, radius / UNIT, angle, reach, angle + Math.atan2(round, in),
                    0.3 + 0.12 * Math.hypot(in, round), Math.min(1, x * 5));
        }
    }

    private static void streak(GuiGraphicsExtractor g, int i, int cx, int cy, double unit, double angle, double reach,
                               double direction, double length, double strength) {
        Fx.sprite(g, Fx.STREAK, cx + Math.cos(angle) * reach * unit, cy + Math.sin(angle) * reach * unit,
                length * unit, 0.16 * unit, direction, SPARKS[i % SPARKS.length], strength);
    }
}
