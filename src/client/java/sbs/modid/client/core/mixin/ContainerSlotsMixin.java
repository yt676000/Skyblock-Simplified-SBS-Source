/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import java.util.List;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.core.gui.SlotScreen;
import sbs.modid.client.helper.storage.StorageOverviewOverlay;

/** The slot widgets of a container screen, for {@link SlotScreen}. */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerSlotsMixin implements SlotScreen {

    @Shadow
    @Final
    private List<SlotGroup> slotGroups;

    @Shadow
    protected int leftPos;

    @Shadow
    protected int topPos;

    @Shadow
    protected abstract SlotWidget getHoveredSlot();

    /** The storage workspace covers the menu: no key or click may reach a slot nobody can see. */
    @Inject(method = "getHoveredSlot", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$noSlotBehindStorage(CallbackInfoReturnable<SlotWidget> cir) {
        if (StorageOverviewOverlay.getInstance().isWorkspaceActive((AbstractContainerScreen<?>) (Object) this)) {
            cir.setReturnValue(null);
        }
    }

    @Override
    public Slot skyblockSimplified$slotUnderCursor() {
        SlotWidget widget = getHoveredSlot();
        return widget == null ? null : widget.slot();
    }

    @Override
    public void skyblockSimplified$placeSlots() {
        for (SlotGroup group : slotGroups) {
            for (SlotWidget widget : group.children()) {
                widget.setY(widget.slot().y + topPos - 1);
            }
            group.updateX(leftPos);   // also measures the group again, so it comes last
        }
    }
}
