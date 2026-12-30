/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import com.google.gson.annotations.SerializedName;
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
    /** Took the place of the sword wings Blades; whoever had chosen those gets these. */
    @SerializedName(value = "MECHA_BLADES", alternate = "BLADE")
    MECHA_BLADES("Mecha Blades", "mecha_blade"),
    RUNE("Runes", "rune"),
    LASER("Laser", "laser"),
    SPELLBOOK("Spellbook", "spellbook", Shed.GLYPHS, true),
    MOON("Moon", "moon"),
    GLASS("Shattered Glass", "glass"),
    REDSTONE("Redstone", "redstone"),
    ELYTRA("Elytra Deluxe", "elytra"),
    ENDER_DRAGON("Ender Dragon", "ender"),
    /** The game's own dragon, see {@link VanillaDragonWings}. */
    VANILLA_DRAGON("Vanilla Dragon", null, Shed.NOTHING),
    HOLOGRAM("Hologram", "hologram"),
    DRAGONFLY("Cyber Dragonfly", "dragonfly"),
    WATERFALL_SLOT("Waterfall Slot", "waterfall_slot"),
    WATERFALL_JETS("Waterfall Jets", "waterfall_jets"),
    ANGEL("Angel", "angel"),
    RAVEN("Raven", "raven"),
    STEAMPUNK("Steampunk", "steampunk"),
    STEAM_GLIDER("Steam Glider", "steam_glider"),
    // Flat pixel pictures on stiff parts that slide over each other.
    ENERGY_BLADES("Energy Blades", "energy_blades"),
    SILVER_PLATES("Silver Plates", "silver_plates"),
    BAT("Bat", "bat"),
    ICE_SHARDS("Ice Shards", "ice_shards"),
    /** Few long straight blades of glass; {@link #GLASS} has many small splinters. */
    SHATTERED_BLADES("Glass Blades", "shattered_blades"),
    // Glass on machines: "Edge" has the arm of the Mecha Blades, "Mecha" that of the Mecha wings. "Shard" is broken glass, "Px" pixel art.
    GLASS_EDGE("Glass Edge", "glass_mecha_blades_whole"),
    SHARD_EDGE("Shard Edge", "glass_mecha_blades"),
    PIXEL_GLASS_EDGE("Px Glass Edge", "glass_mecha_blades_pixel_whole"),
    PIXEL_SHARD_EDGE("Px Shard Edge", "glass_mecha_blades_pixel"),
    GLASS_MECHA("Glass Mecha", "glass_mecha_whole"),
    SHARD_MECHA("Shard Mecha", "glass_mecha"),
    PIXEL_GLASS_MECHA("Px Glass Mecha", "glass_mecha_pixel_whole"),
    PIXEL_SHARD_MECHA("Px Shard Mecha", "glass_mecha_pixel");

    /** What comes off the wings. */
    enum Shed { NOTHING, FLAMES, SNOWFLAKES, GLYPHS }

    private final String label;
    private final String file;
    private final Identifier texture;
    private final Identifier tintTexture;
    final Shed shed;
    private final boolean baked;
    private FeatherWings feathers;   // render thread only

    WingStyle(String label, String model) {
        this(label, model, Shed.NOTHING, true);
    }

    WingStyle(String label, String file, Shed shed) {
        this(label, file, shed, false);
    }

    /** @param baked whether {@code file} is a {@link BakedModel} */
    WingStyle(String label, String file, Shed shed, boolean baked) {
        this.label = label;
        this.file = file;
        this.texture = baked || file == null ? null : SkyblockSimplifiedSBS.id("textures/wings/" + file + ".png");
        this.tintTexture = baked || file == null ? null : SkyblockSimplifiedSBS.id("textures/wings/" + file + "_tint.png");
        this.shed = shed;
        this.baked = baked;
    }

    public String label() {
        return label;
    }

    /** The file of its {@link BakedModel}, {@code null} for the wings that are drawn in another way. */
    String model() {
        return baked ? file : null;
    }

    /** Whether it has the engine of the Mecha wings. */
    public boolean hasEngine() {
        return this == MECHA || this == GLASS_MECHA || this == SHARD_MECHA || this == PIXEL_GLASS_MECHA || this == PIXEL_SHARD_MECHA;
    }

    /** Whether some of it shines by itself; ice and scales are lit by the world. */
    public boolean glows() {
        return this != FROST && this != DRAGON && this != VANILLA_DRAGON && this != MOON && this != ELYTRA
                && this != ANGEL && this != RAVEN && this != SILVER_PLATES && this != BAT;
    }

    /** Whether a piece on its back shines apart from the wings: its file has a {@link BakedModel.Layer#core} layer. */
    public boolean lightsCore() {
        return this == MECHA_BLADES || baked && file.startsWith("glass_mecha");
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
