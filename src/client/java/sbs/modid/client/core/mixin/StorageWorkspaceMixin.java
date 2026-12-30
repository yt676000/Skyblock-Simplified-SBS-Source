/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.dungeons.casing.ui.RewardChestReveal;
import sbs.modid.client.helper.storage.StorageOverviewOverlay;

/**
 * While the storage workspace covers a menu, the menu itself is not drawn: no slots, labels, carried
 * item or tooltip. The workspace draws its own, and its backdrop may be see-through, so anything left
 * here would show between the cards. The same goes for the case opening over a reward chest. {@code StorageBackgroundMixin} does the same for the texture.
 *
 * <p>The hovered slot is cleared with it. Vanilla would otherwise keep the one from under the cursor
 * in the covered menu, and the drop and number keys would act on an item the player cannot see.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class StorageWorkspaceMixin {

    @Shadow
    protected Slot hoveredSlot;

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$coveredByStorage(GuiGraphicsExtractor g, int mouseX, int mouseY,
                                                     float partialTick, CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        if (StorageOverviewOverlay.getInstance().isWorkspaceActive(screen)
                || RewardChestReveal.getInstance().isActive(screen)) {
            hoveredSlot = null;
            ci.cancel();
        }
    }
}
