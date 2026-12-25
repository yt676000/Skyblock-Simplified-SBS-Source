/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.economy.auctions.ui.AhFlipDesk;
import sbs.modid.client.economy.auctions.ui.FlipDeskSign;

/**
 * Keeps the AH Flip Screen on screen over the price and duration signs it asked for itself. Mouse
 * clicks arrive through {@link SearchSignMouseMixin}, since a sign screen declares no mouse method.
 */
@Mixin(value = AbstractSignEditScreen.class, priority = 500)
public abstract class AhFlipDeskSignMixin implements FlipDeskSign {

    @Shadow
    private String[] messages;

    @Shadow
    private int line;

    @Shadow
    private void setMessage(String message) {
    }

    @Override
    public String[] sbs$signLines() {
        return messages;
    }

    @Override
    public void sbs$writeFirstLine(String text) {
        line = 0;
        setMessage(text);
    }

    private boolean sbs$covered() {
        return AhFlipDesk.getInstance().coversSign((AbstractSignEditScreen) (Object) this);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void sbs$flipDeskRender(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (sbs$covered()) {
            AhFlipDesk.getInstance().render(null, g, mouseX, mouseY);
            ci.cancel();
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void sbs$flipDeskKey(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (sbs$covered()) {
            AhFlipDesk.getInstance().key(event);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void sbs$flipDeskTyped(CharacterEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (sbs$covered()) {
            AhFlipDesk.getInstance().typed(event);
            cir.setReturnValue(true);
        }
    }
}
