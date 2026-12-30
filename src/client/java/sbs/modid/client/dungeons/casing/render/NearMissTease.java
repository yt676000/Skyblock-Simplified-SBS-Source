/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.audio.SbsSounds;

/**
 * A big win that begins and fizzles out: while the rare item creeps towards the payline the picture darkens
 * and the jackpot's light gathers around it, and when the reel springs away the light goes out in a puff of
 * smoke. It runs inside the reel's own time and never says that something was won.
 */
final class NearMissTease {

    static final long BUILD_MS = 2_000;
    static final long FIZZLE_MS = SlotMachine.NEAR_MISS_SPRING_MS;
    private static final long NOTE_MS = 250;
    private static final int NOTES = (int) (BUILD_MS / NOTE_MS);

    private NearMissTease() {
    }

    /**
     * @param big   the full build-up; otherwise a weaker one
     * @param since from {@link SlotMachine#sinceMissed}
     */
    static void render(GuiGraphicsExtractor g, int w, int h, double x, double y, int cell, ItemStack stack,
                       boolean big, long since) {
        if (since < -BUILD_MS || since >= FIZZLE_MS) {
            return;
        }
        double strength = big ? 1 : 0.45;
        double fizzle = Math.clamp(since / (double) FIZZLE_MS, 0, 1);
        double build = since < 0 ? 1 + since / (double) BUILD_MS : 1;
        g.fill(0, 0, w, h, (int) (0x98 * strength * build * (1 - fizzle)) << 24 | 0x05020C);
        // The jackpot's own light and sparks up to just before the blast. Then it lets go and drifts apart again.
        int radius = h / 6;
        JackpotLight.draw(g, w, h, (int) x, (int) y, radius, big, strength * Math.exp(-fizzle * 5),
                -JackpotLight.BLAST * Math.clamp(since < 0 ? 1 - build : fizzle * 0.6, 0.02, 1));
        if (since < 0) {
            JackpotLoot.drawIn(g, (int) x, (int) y, radius, big, build);
        }
        // The item itself, above the dark.
        double size = cell * (0.8 + 0.45 * build * strength * (1 - fizzle));
        if (fizzle < 0.6) {
            CaseOpeningView.drawIcon(g, stack, x, y, size, size);
        }
        if (since > 0) {
            for (int i = 0; i < (big ? 14 : 7); i++) {
                double angle = Fx.random(i, 62) * Math.PI * 2;
                double out = cell * (0.2 + 1.3 * Fx.random(i, 63)) * Math.sqrt(fizzle);
                Fx.sprite(g, smoke(fizzle), x + Math.cos(angle) * out, y + Math.sin(angle) * out * 0.6
                        - cell * 0.9 * fizzle, cell * 0.5, cell * 0.5, 0, 0x8C8C94, 0.8 * (1 - fizzle));
            }
        }
    }

    /** The game's own smoke, which gets smaller as it ages. */
    private static Identifier smoke(double age) {
        return Identifier.withDefaultNamespace("textures/particle/generic_"
                + Math.clamp(7 - (int) (age * 8), 0, 7) + ".png");
    }

    /** Sounds that should have played by now: rising notes, then one that sags. */
    static int soundsDue(long since) {
        return since < -BUILD_MS ? 0 : since < 0 ? (int) Math.min(NOTES, (since + BUILD_MS) / NOTE_MS + 1) : NOTES + 1;
    }

    static void sound(int index, boolean big) {
        float volume = big ? 0.7f : 0.35f;
        if (index < NOTES) {
            SbsSounds.play(SoundEvents.NOTE_BLOCK_PLING.value(), volume, 0.7f + index * 0.14f);
        } else {
            SbsSounds.play(SoundEvents.FIRE_EXTINGUISH, volume * 0.5f, 0.6f);
            SbsSounds.play(SoundEvents.NOTE_BLOCK_BASS.value(), volume, 0.55f);
        }
    }
}
