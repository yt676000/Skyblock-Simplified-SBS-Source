/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.ui.hud.edit.logic.HudLayout;

/**
 * Leaves out the vanilla parts around the hotbar while the storage workspace draws its own inventory
 * there. Without it a clear or see-through background showed the hotbar through the inventory row.
 *
 * <p>Only the parts that are no {@code HudElement}. The hotbar and the action bar are hidden through
 * {@code HudLayout.isHidden} in {@code HudMixin}: cancelling those here as well could skip the call
 * that takes their transform off the pose stack again.
 */
@Mixin(Hud.class)
public abstract class StorageHudMixin {

    @Inject(method = "extractPlayerHealth", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$storageHealth(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (HudLayout.bottomCovered()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractVehicleHealth", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$storageVehicle(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (HudLayout.bottomCovered()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$storageItemName(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (HudLayout.bottomCovered()) {
            ci.cancel();
        }
    }

    @WrapWithCondition(method = "extractHotbarAndDecorations", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
    private boolean skyblockSimplified$storageBarBackground(ContextualBar bar, GuiGraphicsExtractor g, DeltaTracker d) {
        return !HudLayout.bottomCovered();
    }

    @WrapWithCondition(method = "extractHotbarAndDecorations", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
    private boolean skyblockSimplified$storageBar(ContextualBar bar, GuiGraphicsExtractor g, DeltaTracker d) {
        return !HudLayout.bottomCovered();
    }

    @WrapWithCondition(method = "extractHotbarAndDecorations", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractExperienceLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"))
    private boolean skyblockSimplified$storageLevel(GuiGraphicsExtractor g, Font font, int level) {
        return !HudLayout.bottomCovered();
    }
}
