/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import java.util.List;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import sbs.modid.client.core.gui.BackdropScreen;

/** The list is the one {@code addRenderableWidget} fills, so a layer keeps its place among the widgets. */
@Mixin(Screen.class)
public abstract class ScreenBackdropMixin implements BackdropScreen {

    @Shadow
    @Final
    private List<Renderable> renderables;

    @Override
    public <T extends Renderable> T addRenderableOnly(T layer) {
        renderables.add(layer);
        return layer;
    }
}
