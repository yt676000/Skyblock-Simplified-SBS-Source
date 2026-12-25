/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import sbs.modid.client.core.keybind.Keys;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.skills.fishing.logic.LotusWikiLinks;

/**
 * Shift + left click on a Lotus Atoll task, Trophy Frog or Trophy Fish opens its wiki page in the
 * in-game browser instead of sending the (useless) quick-move click to the menu. Every other click,
 * and every other menu, stays vanilla.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class LotusWikiClickMixin {

    @Shadow
    protected Slot hoveredSlot;

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$lotusWikiClick(MouseButtonEvent event, boolean doubled,
                                                   CallbackInfoReturnable<Boolean> cir) {
        if (Keys.button(event) != 0 || !event.hasShiftDown() || this.hoveredSlot == null
                || !this.hoveredSlot.hasItem()) {
            return;
        }
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (self.getTitle() == null) {
            return;
        }
        String url = LotusWikiLinks.urlFor(self.getTitle().getString(), this.hoveredSlot.getItem());
        if (url != null && LotusWikiLinks.open(url)) {
            cir.setReturnValue(true);
        }
    }
}
