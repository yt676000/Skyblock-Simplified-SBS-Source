/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.economy.auctions.ui.AhFlipDesk;

/**
 * While the AH Flip Screen covers a menu, all of that menu's input belongs to the page. The slots
 * are hidden, so nothing else may act on them. Lower priority than every other container input mixin
 * ({@code SlotHotkeyMixin} is 900), because the lower one is asked first.
 */
@Mixin(value = AbstractContainerScreen.class, priority = 500)
public abstract class AhFlipDeskInputMixin {

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void sbs$flipDeskClick(MouseButtonEvent event, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (AhFlipDesk.getInstance().covers(self)) {
            AhFlipDesk.getInstance().click(self, event, doubled);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void sbs$flipDeskDrag(MouseButtonEvent event, double dragX, double dragY,
                                  CallbackInfoReturnable<Boolean> cir) {
        if (AhFlipDesk.getInstance().covers((AbstractContainerScreen<?>) (Object) this)) {
            AhFlipDesk.getInstance().drag(event);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void sbs$flipDeskRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (AhFlipDesk.getInstance().covers((AbstractContainerScreen<?>) (Object) this)) {
            AhFlipDesk.getInstance().release();
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void sbs$flipDeskScroll(double mouseX, double mouseY, double scrollX, double scrollY,
                                    CallbackInfoReturnable<Boolean> cir) {
        if (AhFlipDesk.getInstance().covers((AbstractContainerScreen<?>) (Object) this)) {
            AhFlipDesk.getInstance().scroll(mouseX, mouseY, scrollY);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void sbs$flipDeskKey(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (AhFlipDesk.getInstance().covers((AbstractContainerScreen<?>) (Object) this)) {
            AhFlipDesk.getInstance().key(event);
            cir.setReturnValue(true);
        }
    }
}
