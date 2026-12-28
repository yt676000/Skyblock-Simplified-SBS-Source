/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.wings.ArmorLayer;
import sbs.modid.client.helper.wings.CyberWings;
import sbs.modid.client.helper.wings.WingLayer;
import sbs.modid.client.helper.wings.WornArmor;

/**
 * The Wardrobe's wings and armour: adds their layers to both player renderers (wide and slim arms) and
 * hands each render state what it wears. {@link SbsCapeMixin} changes other fields of the state, so the
 * order of the two extraction hooks does not matter.
 */
@Mixin(AvatarRenderer.class)
public abstract class CyberWingsMixin
        extends LivingEntityRenderer<AbstractClientPlayer, AvatarRenderState, PlayerModel> {

    /** Never called: a mixin that extends its target's parent needs one to compile. */
    private CyberWingsMixin(EntityRendererProvider.Context context, PlayerModel model, float shadowRadius) {
        super(context, model, shadowRadius);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void skyblockSimplified$addWings(EntityRendererProvider.Context context, boolean slim,
                                             CallbackInfo ci) {
        this.addLayer(new WingLayer(this));
        this.addLayer(new ArmorLayer(this));
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void skyblockSimplified$wearWings(Avatar entity, AvatarRenderState state, float partialTick,
                                              CallbackInfo ci) {
        CyberWings.extract(entity, state);
        WornArmor.extract(entity, state);
    }
}
