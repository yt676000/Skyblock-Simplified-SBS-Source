/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.helper.loadouts.PreviewEntities;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Decides who wears the armour of the wardrobe: your own player and the model in the wardrobe. The Loadouts and Player
 * Viewer models keep the armour they are there to show.
 *
 * <p>It takes the place of the worn armour, because thick helmets and chestplates would stick through its
 * plates. Only the picture changes: the items stay on the player, only their drawing is left out.
 */
public final class WornArmor {

    /** Read on a worker the first time it is needed; until then the worn armour stays visible. */
    private static final Map<ArmorKind, CompletableFuture<ArmorRig>> RIGS = new EnumMap<>(ArmorKind.class);
    private static ItemStack capeSpacer;

    private WornArmor() {
    }

    /** Runs at the end of every player's render-state extraction. */
    public static void extract(Avatar entity, AvatarRenderState state) {
        WingWearer wearer = (WingWearer) state;
        wearer.sbs$setArmor(null);
        SBSConfig.WardrobeSettings wardrobe = ConfigManager.getInstance().get().wardrobe;
        ArmorSettings settings = wardrobe.armor;
        // Invisible, the worn armour is what others see of you, so it stays as it is.
        if (!settings.enabled || state.isInvisible) {
            return;
        }
        if (entity != Minecraft.getInstance().player && entity.getId() != PreviewEntities.WARDROBE_PLAYER_ID) {
            return;
        }
        ArmorRig worn = rig(settings.kind());
        if (worn == null) {
            return;
        }
        long now = System.nanoTime();
        worn.update(settings, now);
        worn.showChroma(ColorSync.chroma(wardrobe, worn.chroma, now));
        wearer.sbs$setArmor(worn);
        hideSkinLayers(state);
        if (settings.covers(EquipmentSlot.CHEST) && !state.chestEquipment.is(Items.ELYTRA)) {
            // Vanilla hangs the cape further back over a chestplate, and these plates need that room too.
            state.chestEquipment = capeSpacer();
        }
        if (settings.covers(EquipmentSlot.HEAD)) {
            // Heads and blocks are not armour to vanilla and come from here.
            state.headItem.clear();
            state.wornHeadType = null;
            state.wornHeadProfile = null;
        }
    }

    /** The second layer of the skin stands off as far as the armour's lining and would show through it. */
    public static void hideSkinLayers(AvatarRenderState state) {
        ArmorRig worn = ((WingWearer) state).sbs$armor();
        if (worn == null) {
            return;
        }
        ArmorSettings settings = worn.settings;
        if (worn.kind.inPieces && settings.covers(EquipmentSlot.HEAD)) {
            state.showHat = false;
        }
        if (settings.covers(EquipmentSlot.CHEST)) {
            state.showJacket = false;
            state.showLeftSleeve = false;
            state.showRightSleeve = false;
        }
        if (settings.covers(EquipmentSlot.LEGS) || settings.covers(EquipmentSlot.FEET)) {
            state.showLeftPants = false;
            state.showRightPants = false;
        }
    }

    /** Whether the armour worn in {@code slot} is left out for this wearer. */
    public static boolean hides(WingWearer wearer, EquipmentSlot slot) {
        ArmorRig worn = wearer.sbs$armor();
        return worn != null && worn.settings.covers(slot);
    }

    private static ArmorRig rig(ArmorKind kind) {
        return RIGS.computeIfAbsent(kind, key -> CompletableFuture
                .supplyAsync(() -> new ArmorRig(key, ArmorMesh.load(key)), SbsExecutors.worker())
                .exceptionally(error -> {
                    SkyblockSimplifiedSBS.LOGGER.error(
                            "[SBS][Wardrobe] could not read the {} Armour, the worn armour stays", key.label(), error);
                    return null;
                })).getNow(null);
    }

    private static ItemStack capeSpacer() {
        if (capeSpacer == null) {
            capeSpacer = new ItemStack(Items.IRON_CHESTPLATE);
        }
        return capeSpacer;
    }
}
