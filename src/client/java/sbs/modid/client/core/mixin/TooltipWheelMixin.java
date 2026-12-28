/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.core.api.ScreenAccess;
import sbs.modid.client.core.keybind.CommandKeybind;
import sbs.modid.client.core.keybind.Keys;
import sbs.modid.client.helper.tooltip.ScrollableTooltips;

/**
 * The wheel over a tooltip too long for the screen, on every screen that is not a container: chat,
 * the Player Viewer, the mod's own pages. They all show the trimmed page, so they all need the
 * wheel; asking for it screen by screen left most of them out.
 *
 * <p>Containers keep their check in {@code ContainerSearchBarMixin}, behind wheel-bound slot hotkeys.
 * Ctrl + wheel stays with the screen opacity.
 */
@Mixin(MouseHandler.class)
public abstract class TooltipWheelMixin {

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$scrollTooltip(long window, double xOffset, double yOffset, CallbackInfo ci) {
        var screen = ScreenAccess.current();
        if (screen == null || screen instanceof AbstractContainerScreen<?>
                || window != Minecraft.getInstance().getWindow().handle()
                || Keys.heldModifiers() == CommandKeybind.MOD_CTRL) {
            return;
        }
        if (ScrollableTooltips.getInstance().onMouseScroll(yOffset)) {
            ci.cancel();
        }
    }
}
