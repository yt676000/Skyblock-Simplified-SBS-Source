/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import net.minecraft.resources.Identifier;
import sbs.modid.SkyblockSimplifiedSBS;

/** The pairs of wings in the wardrobe. The names are saved in the config: never rename one. */
public enum WingStyle {
    /** Drawn from {@link WingMesh}; the others are painted feathers, see {@link FeatherWings}. */
    CYBER("Cyber", null, Shed.NOTHING),
    BLAZE("Blaze", "blaze", Shed.FLAMES),
    FROST("Frost", "frost", Shed.SNOWFLAKES),
    AURORA("Aurora", "aurora_hd", Shed.NOTHING),
    /** Bones and skin instead of feathers, see {@link DragonWings}. */
    DRAGON("Dragon", "dragon", Shed.NOTHING),
    // The rest move by themselves, see BakedModel.
    DEMON("Demon", "demon"),
    NEON("Neon", "neon"),
    MECHA("Mecha", "mecha"),
    GHOST("Ghost", "ghost"),
    EQUALIZER("Equalizer", "equalizer"),
    GALAXY("Galaxy", "galaxy"),
    BLADE("Blades", "blade"),
    RUNE("Runes", "rune"),
    LASER("Laser", "laser"),
    SPELLBOOK("Spellbook", "spellbook"),
    MOON("Moon", "moon"),
    GLASS("Shattered Glass", "glass"),
    REDSTONE("Redstone", "redstone"),
    ELYTRA("Elytra Deluxe", "elytra"),
    ENDER_DRAGON("Ender Dragon", "ender"),
    HOLOGRAM("Hologram", "hologram"),
    DRAGONFLY("Cyber Dragonfly", "dragonfly"),
    WATERFALL_SLOT("Waterfall Slot", "waterfall_slot"),
    WATERFALL_JETS("Waterfall Jets", "waterfall_jets");

    /** What comes off the feathers. */
    enum Shed { NOTHING, FLAMES, SNOWFLAKES }

    private final String label;
    private final String file;
    private final Identifier texture;
    private final Identifier tintTexture;
    final Shed shed;
    private final boolean baked;
    private FeatherWings feathers;   // render thread only

    WingStyle(String label, String model) {
        this.label = label;
        file = model;
        texture = null;
        tintTexture = null;
        shed = Shed.NOTHING;
        baked = true;
    }

    WingStyle(String label, String file, Shed shed) {
        this.label = label;
        this.file = file;
        this.texture = file == null ? null : SkyblockSimplifiedSBS.id("textures/wings/" + file + ".png");
        this.tintTexture = file == null ? null : SkyblockSimplifiedSBS.id("textures/wings/" + file + "_tint.png");
        this.shed = shed;
        baked = false;
    }

    public String label() {
        return label;
    }

    /** The file of its {@link BakedModel}, {@code null} for the wings that are drawn in another way. */
    String model() {
        return baked ? file : null;
    }

    /** Whether some of it shines by itself; ice and scales are lit by the world. */
    public boolean glows() {
        return this != FROST && this != DRAGON && this != BLADE && this != MOON && this != ELYTRA;
    }

    public boolean shedsParticles() {
        return shed != Shed.NOTHING;
    }

    Identifier texture() {
        return texture;
    }

    /** The painting in grey, to be coloured. */
    Identifier tintTexture() {
        return tintTexture;
    }

    /** The shape, read from the jar the first time someone wears it; {@code null} for wings without feathers. */
    FeatherWings feathers() {
        if (feathers == null && texture != null && this != DRAGON) {
            feathers = FeatherWings.load(file);
        }
        return feathers;
    }
}
