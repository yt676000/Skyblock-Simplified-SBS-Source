/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import sbs.modid.client.core.keybind.Keys;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.overlayinspector.OverlayInspector;

/**
 * Keeps clicks out of the world while the Overlay Inspector's pointer is up.
 *
 * <p>{@code onButton} is swallowed whole while inspecting – a click on an overlay must not also
 * swing the weapon behind it, and vanilla would answer it by taking the free mouse back. Switching
 * the inspector off releases every key, so a button whose release was swallowed cannot stay stuck
 * down.
 *
 * <p>The hook is one field read while the inspector is off.
 */
@Mixin(MouseHandler.class)
public abstract class InspectorMouseMixin {

    /** GLFW {@code GLFW_PRESS}. */
    private static final int SBS_PRESS = 1;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$inspectorClick(long window, MouseButtonInfo button, int action,
                                                   CallbackInfo ci) {
        OverlayInspector inspector = OverlayInspector.getInstance();
        if (!inspector.isActive()) {
            return;
        }
        if (action == SBS_PRESS) {
            inspector.onClick(Keys.button(button));
        }
        ci.cancel();
    }
}
