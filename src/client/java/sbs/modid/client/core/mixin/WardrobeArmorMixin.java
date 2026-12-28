/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.wings.WingWearer;
import sbs.modid.client.helper.wings.WornArmor;

/** Leaves out the worn armour of a player who has an armour of the Wardrobe on. */
@Mixin(HumanoidArmorLayer.class)
public abstract class WardrobeArmorMixin {

    @Inject(method = "renderArmorPiece", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$hideWornArmor(PoseStack pose, SubmitNodeCollector collector, ItemStack stack,
                                                  EquipmentSlot slot, int light, HumanoidRenderState state,
                                                  CallbackInfo ci) {
        if (state instanceof WingWearer wearer && WornArmor.hides(wearer, slot)) {
            ci.cancel();
        }
    }
}
