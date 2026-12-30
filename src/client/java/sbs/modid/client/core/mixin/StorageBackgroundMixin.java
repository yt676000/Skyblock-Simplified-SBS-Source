/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.dungeons.casing.ui.RewardChestReveal;
import sbs.modid.client.helper.storage.StorageOverviewOverlay;

/**
 * Leaves out the chest texture while the storage workspace covers the menu, see
 * {@code StorageWorkspaceMixin}. After the super call, so the game behind is still dimmed.
 */
@Mixin(ContainerScreen.class)
public abstract class StorageBackgroundMixin {

    /** The case opening shows the world itself and dims it on its own. */
    @Inject(method = "extractBackground", cancellable = true, at = @At("HEAD"))
    private void skyblockSimplified$noChestBehindCaseOpening(GuiGraphicsExtractor g, int mouseX, int mouseY,
                                                             float partialTick, CallbackInfo ci) {
        if (RewardChestReveal.getInstance().isActive((ContainerScreen) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractBackground", cancellable = true,
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                    target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
    private void skyblockSimplified$noChestBehindStorage(GuiGraphicsExtractor g, int mouseX, int mouseY,
                                                         float partialTick, CallbackInfo ci) {
        if (StorageOverviewOverlay.getInstance().isWorkspaceActive((ContainerScreen) (Object) this)) {
            ci.cancel();
        }
    }
}
