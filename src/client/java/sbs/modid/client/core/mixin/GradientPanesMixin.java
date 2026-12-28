/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.helper.visual.render.GradientPanes;

/**
 * Restyle Menu Panes ({@link GradientPanes}): a filler pane's slot is painted as part of the
 * gradient surface and its own item render is skipped.
 *
 * <p>The per-menu decision is made by {@code SbsContainerThemeMixin} at the HEAD of
 * {@code extractSlots}, because the reskin has to know it before it draws its cells and two HEAD
 * hooks have no order worth relying on. The per-slot draw is here, at the HEAD of
 * {@code extractSlot}, which runs after any reskin. Cancelling it skips only that slot's item.
 *
 * <p>The Hidden and Color styles also take the pane out of vanilla's slot lookup. {@code getHoveredSlot} is
 * the one place the hover highlight, the tooltip, the number and drop keys, the click, the drag and
 * the release all get their slot from, so a hidden pane answers like the gap between two slots.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class GradientPanesMixin {

    @Inject(method = "getHoveredSlot", at = @At("RETURN"), cancellable = true)
    private void skyblockSimplified$skipHiddenPane(CallbackInfoReturnable<SlotWidget> cir) {
        SlotWidget widget = cir.getReturnValue();
        if (widget != null && GradientPanes.blocks((AbstractContainerScreen<?>) (Object) this, widget.slot())) {
            cir.setReturnValue(null);
        }
    }
}
