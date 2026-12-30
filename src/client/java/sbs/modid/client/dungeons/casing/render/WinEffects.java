/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;
import sbs.modid.client.core.audio.SbsSounds;
import sbs.modid.client.dungeons.casing.logic.RevealPick;

/**
 * What happens when a machine stops: louder the better its best item is. Everything is drawn from the
 * time since the stop alone, so nothing has to be updated or cleaned up, and it runs on while the
 * player can already close.
 */
public final class WinEffects {

    /** The level from which the whole screen joins in. */
    public static final int BIG = 4;
    public static final int MAX = 5;

    private static final long SHAKE_MS = 450;
    private static final long BURST_MS = 1_800;
    private static final long NOTE_MS = 90;
    /** How long a machine takes to go dark on a loss. Short: a bad chest should cost no time. */
    static final long LOST_MS = 500;
    private static final int[] CONFETTI = {0xFF5555, 0x55FF55, 0x55FFFF, 0xFFFF55, 0xFF55FF, 0xFFAA00};

    private WinEffects() {
    }

    /** 1 (nothing special) to 5, by price; by rarity for an item that has no price. */
    public static int level(RevealPick.Candidate item) {
        if (item.value() == null) {
            return switch (item.rarity()) {
                case COMMON, UNCOMMON -> 1;
                case RARE -> 2;
                case EPIC -> 3;
                case LEGENDARY -> 4;
                case MYTHIC, SPECIAL, DIVINE -> 5;
            };
        }
        long value = item.value();
        return value >= 50_000_000 ? 5 : value >= 5_000_000 ? 4 : value >= 1_000_000 ? 3 : value >= 100_000 ? 2 : 1;
    }

    /** How far the picture is off its place, in pixels, {@code axis} 0 or 1. */
    static int shake(int level, long since, int axis) {
        if (level < BIG || since < 0 || since >= SHAKE_MS) {
            return 0;
        }
        double fade = 1 - since / (double) SHAKE_MS;
        return (int) Math.round(Math.sin(since / (axis == 0 ? 17.0 : 23.0)) * (level - 1) * fade);
    }

    /** Behind the machine: turning rays of light. */
    static void behind(GuiGraphicsExtractor g, int level, int rgb, int cx, int cy, int reach, long since) {
        if (level < BIG) {
            return;
        }
        double in = Math.min(1.0, since / 200.0);
        Fx.sprite(g, Fx.GLOW, cx, cy, reach * 2.2, reach * 2.2, 0, rgb, 0.7 * in);
        for (int ray = 0; ray < 12; ray++) {
            Fx.ray(g, Fx.BEAM, cx, cy, reach * 1.2, reach * 0.22, ray * Math.PI / 6 + since / 2_500.0,
                    ray % 2 == 0 ? rgb : 0xFFE9A0, 0.6 * in);
        }
    }

    /** Around the machine: a pulsing glow. */
    static void frame(GuiGraphicsExtractor g, int level, int rgb, int x, int y, int w, int h, long since) {
        if (level < 3) {
            return;
        }
        double pulse = 0.6 + 0.4 * Math.sin(since / 160.0);
        for (int ring = 1; ring <= level; ring++) {
            int color = (int) (0xD0 * pulse / ring) << 24 | rgb;
            CaseOpeningView.outline(g, x - ring, y - ring, w + ring * 2, h + ring * 2, color);
        }
    }

    /** On top: sparks from the best item, and coins and confetti for a big one. */
    static void burst(GuiGraphicsExtractor g, int level, int rgb, int cx, int cy, long since) {
        if (level == 0 || since >= BURST_MS) {
            return;
        }
        int alpha = (int) (0xFF * (1 - since / (double) BURST_MS)) << 24;
        double t = since / 1000.0;
        int sparks = 6 + 6 * level;
        for (int i = 0; i < sparks; i++) {
            double angle = i * Math.PI * 2 / sparks;
            double reach = (18 + 14 * level + 9 * (i % 3)) * (1 - Math.exp(-4 * t));
            int x = cx + (int) (Math.cos(angle) * reach);
            int y = cy + (int) (Math.sin(angle) * reach);
            Fx.sprite(g, Fx.STAR, x, y, 9, 9, 0, rgb, 1 - since / (double) BURST_MS);
        }
        if (level < BIG) {
            return;
        }
        int pieces = level == MAX ? 90 : 45;
        for (int i = 0; i < pieces; i++) {
            // Thrown up and out at its own speed, then falling.
            double spread = (i * 0.618034) % 1.0;
            double lift = (i * 0.414214) % 1.0;
            int x = cx + (int) ((spread - 0.5) * 420 * t);
            int y = cy + (int) (-(120 + 160 * lift) * t + 190 * t * t);
            if (level == MAX && i % 2 == 1) {
                g.fill(x, y, x + 2, y + 3, alpha | CONFETTI[i / 2 % CONFETTI.length]);
            } else {
                double size = 9 * (1 - since / (double) BURST_MS);
                CaseOpeningView.drawIcon(g, CaseIcons.treasure(i), x, y,
                        size * Math.max(0.15, Math.abs(Math.sin(since / 90.0 + i))), size);
            }
        }
    }

    /** A reel has stopped. */
    static void stopSound() {
        SbsSounds.play(SoundEvents.NOTE_BLOCK_HAT.value(), 0.5f, 1.2f);
    }

    /** The notes that should have sounded by now, one after the other and rising. */
    static int notesDue(int level, long since) {
        return since < 0 ? 0 : (int) Math.min(level * 2L, since / NOTE_MS + 1);
    }

    /** Two falling notes. */
    static int lostNotesDue(long since) {
        return since < 0 ? 0 : since < 220 ? 1 : 2;
    }

    static void lostNote(int index) {
        SbsSounds.play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, index == 0 ? 0.9f : 0.67f);
    }

    static void note(int level, int index) {
        SbsSounds.play(SoundEvents.NOTE_BLOCK_PLING.value(), 0.7f, (float) Math.min(2.0, 0.8 + index * 0.13));
        if (index == 0 && level >= BIG) {
            SbsSounds.play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE.value(), 0.8f, 1.0f);
        }
    }
}
