/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Items;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.helper.loadouts.PreviewEntities;

/**
 * Decides who wears the wardrobe's wings and aura and moves them: your own player, and the menu previews that
 * carry your profile. Nobody else, because the choice exists only on this computer.
 */
public final class CyberWings {
    private static final float CHESTPLATE_BACK = 3;
    /** The back plates in {@code armor/aurora.json}. */
    private static final float AURORA_BACK = 3.3f;
    /** Room for a cape that hangs down at rest. */
    private static final float CAPE = 1.6f;


    /** Your player, in the world and in the inventory picture. */
    private static final WingRig OWN = new WingRig();
    /** The Loadouts and Player Viewer models, which stand still while your player may be running. */
    private static final WingRig MENU = new WingRig();
    /** The model in the wardrobe, which acts out the pose picked there. */
    private static final WingRig WARDROBE = new WingRig();

    private static final int LANDING_TICKS = 3;
    private static final HoverMode HOVER = new HoverMode();
    private static final HoverLean LEAN = new HoverLean();
    /** How far every push of the wings lifts your player in flight, in blocks. */
    private static final float BOB_HEIGHT = 0.07f;

    /** The jump or flight switched on in the wardrobe, shown by its model only. */
    public static final WingTrial TRIAL = new WingTrial();

    private static final WingAnimator.Input STANDING = new WingAnimator.Input(0, false, false, true, 0);
    private static WingAnimator.Input wardrobeInput = STANDING;

    /** Whether the Loadouts model copies what your player does right now. */
    private static boolean loadoutMirrors;

    private CyberWings() {
    }

    /** Whether the wings are switched on. */
    public static boolean enabled() {
        return ConfigManager.getInstance().get().wardrobe.wings.enabled;
    }

    /** Whether anything is worn that sticks out far around the player. */
    public static boolean reachesFar() {
        SBSConfig.WardrobeSettings wardrobe = ConfigManager.getInstance().get().wardrobe;
        return wardrobe.wings.enabled || wardrobe.back.enabled || wardrobe.tail.enabled || wardrobe.head.enabled || wardrobe.armor.hasTail();
    }

    /** Set before the Loadouts model is drawn: whether it copies your player, which then includes hover mode. */
    public static void setLoadoutMirrors(boolean mirrors) {
        loadoutMirrors = mirrors;
    }

    /** What the model in the wardrobe is doing in the next frame. */
    public static void setWardrobeInput(WingAnimator.Input input) {
        wardrobeInput = input;
    }

    /** -1..1, the up and down of the wardrobe's model while its wings hold it in the air. */
    public static float wardrobeBob() {
        return WARDROBE.animator.bob();
    }

    /** Runs at the end of every player's render-state extraction. */
    public static void extract(Avatar entity, AvatarRenderState state) {
        WingWearer wearer = (WingWearer) state;
        wearer.sbs$setWings(null);
        wearer.sbs$setCapeHidden(false);
        ((HoverLean.Wearer) state).sbs$setLean(0, 0);
        SBSConfig.WardrobeSettings wardrobe = ConfigManager.getInstance().get().wardrobe;
        WingSettings settings = wardrobe.wings;
        AuraSettings aura = wardrobe.aura.enabled ? wardrobe.aura : null;
        boolean trail = wardrobe.trail.enabled && entity.getId() == PreviewEntities.WARDROBE_PLAYER_ID;
        boolean footprints = wardrobe.footprints.enabled && entity.getId() == PreviewEntities.WARDROBE_PLAYER_ID;
        if (!reachesFar() && aura == null && !trail && !footprints) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !entity.getUUID().equals(minecraft.player.getUUID())) {
            return;
        }
        // Two pairs of wings in the same place: the elytra is the one with a use, so it stays.
        boolean elytra = state.chestEquipment != null && state.chestEquipment.is(Items.ELYTRA);
        WingStyle style = settings.enabled && !elytra ? settings.style() : null;
        boolean tail = wardrobe.tail.enabled || wardrobe.armor.hasTail();
        boolean onBack = wardrobe.back.enabled && !elytra;
        if (style == null && aura == null && !onBack && !tail && !wardrobe.head.enabled && !trail && !footprints) {
            return;
        }
        if (style != null || onBack || tail) {
            // The cape hangs between the back and what is worn on it: it may move, but not swing through them.
            state.capeFlap = Math.clamp(state.capeFlap, 0, 4);
            state.capeLean = Math.clamp(state.capeLean, 0, 12);
            state.capeLean2 = Math.clamp(state.capeLean2, -10, 10);
        }

        boolean capeHidden = hidesCape(wardrobe, elytra);
        wearer.sbs$setCapeHidden(capeHidden);

        WingRig rig;
        WingAnimator.Input input;
        boolean carried = style != null || onBack && wardrobe.back.kind(WornKind.Slot.BACK) == WornKind.JETPACK;
        if (entity == minecraft.player) {
            rig = OWN;
            input = real(minecraft.player, state);
            if (carried) {
                input = lifted(input, input, rig, settings, minecraft.player, state.bodyRot, state);
            }
        } else if (loadoutMirrors && entity.getId() == PreviewEntities.LOADOUT_PLAYER_ID) {
            rig = MENU;
            input = STANDING;
            if (carried) {
                // Moved on from here too: in first person nothing else draws your player.
                float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
                input = lifted(real(minecraft.player, state), input, rig, settings, minecraft.player,
                        Mth.rotLerp(partialTick, minecraft.player.yBodyRotO, minecraft.player.yBodyRot), state);
            }
        } else if (entity.getId() == PreviewEntities.WARDROBE_PLAYER_ID) {
            rig = WARDROBE;
            input = wardrobeInput;
            rig.trail = trail;
            if (trail) {
                LightTrails.moveModel(input, System.nanoTime());
            }
            rig.footprints = footprints;
        } else {
            rig = MENU;
            input = STANDING;
        }
        rig.update(input, style, wardrobe, !elytra, back(wardrobe, state, capeHidden), aura, state, rig == OWN, System.nanoTime());
        wearer.sbs$setWings(rig);
        wearer.sbs$setWingOpacity(settings.opacity());
    }

    /** For the state of a model in a menu: however faint the wings are in the world, there they can be told apart. */
    public static void showInMenu(WingWearer wearer) {
        wearer.sbs$setWingOpacity(WingFade.inMenu(wearer.sbs$wingOpacity()));
    }

    /** Whether the ground is so near that a falling entity reaches it within {@link #LANDING_TICKS}. */
    private static boolean landing(Avatar entity) {
        double fall = entity.getDeltaMovement().y;
        return fall < 0 && !entity.onGround()
                && !entity.level().noCollision(entity, entity.getBoundingBox().expandTowards(0, fall * LANDING_TICKS, 0));
    }

    /** What your player is doing. */
    private static WingAnimator.Input real(LocalPlayer player, AvatarRenderState state) {
        // A rider is never on the ground, but is not jumping either.
        boolean flying = player.getAbilities().flying && !player.isPassenger();
        return new WingAnimator.Input(state.walkAnimationSpeed, player.isSprinting(), state.isCrouching,
                player.onGround() || player.isPassenger(), (float) player.getDeltaMovement().y, flying, landing(player));
    }

    /**
     * Hover mode, and the up and down of a real flight. Only the picture is lifted, the player stays where it is.
     *
     * @param real    what your player is doing
     * @param shown   what the wings of this picture see without hover mode
     * @param bodyYaw your player's, which a picture in a menu is not turned to
     */
    private static WingAnimator.Input lifted(WingAnimator.Input real, WingAnimator.Input shown, WingRig rig,
                                             WingSettings settings, LocalPlayer player, float bodyYaw, AvatarRenderState state) {
        boolean upright = player.getPose() == Pose.STANDING && !state.isCrouching && !player.isPassenger() && !real.flying()
                && !player.isInWater();
        HOVER.advance(settings.hoverMode, upright, real.onGround(), real.verticalSpeed(), System.nanoTime());
        HOVER.follow(real);
        WingAnimator.Input input = HOVER.input(shown);
        float bob = BOB_HEIGHT * rig.animator.bob();
        state.y += HOVER.height() + bob * (real.onGround() ? HOVER.share() : 1);
        state.walkAnimationSpeed *= 1 - HOVER.share();
        LEAN.advance(player.getX() - player.xo, player.getZ() - player.zo, player.isSprinting(), System.nanoTime());
        ((HoverLean.Wearer) state).sbs$setLean(LEAN.forward(bodyYaw) * HOVER.share(),
                LEAN.right(bodyYaw) * HOVER.share());
        return input;
    }

    /**
     * Whether the wearer's cape is left out for what is worn on the back. Wings at 0% opacity hide nothing, or the back
     * would be bare; an elytra takes the place of all of it.
     */
    static boolean hidesCape(SBSConfig.WardrobeSettings wardrobe, boolean elytra) {
        return wardrobe.hideCapeBehindWorn && !elytra
                && (wardrobe.back.enabled || wardrobe.wings.enabled && wardrobe.wings.opacity() > 0);
    }

    /** How far behind the wearer's middle the back ends with what is worn on it, in pixels. */
    private static float back(SBSConfig.WardrobeSettings wardrobe, AvatarRenderState state, boolean capeHidden) {
        float back = wardrobe.armor.enabled && wardrobe.armor.covers(EquipmentSlot.CHEST) ? AURORA_BACK
                : state.chestEquipment == null || state.chestEquipment.isEmpty() ? WingRenderer.BARE_BACK : CHESTPLATE_BACK;
        boolean cape = !capeHidden
                && (wardrobe.sbsCape || state.showCape && state.skin != null && state.skin.cape() != null);
        return cape ? back + CAPE : back;
    }
}
