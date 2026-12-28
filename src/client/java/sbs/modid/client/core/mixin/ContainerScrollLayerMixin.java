/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Gives the container screen the scroll method the other mixins inject into; since Minecraft 26.4 only
 * its slots have one. The low priority puts it in place before the others look for it.
 */
@Mixin(value = AbstractContainerScreen.class, priority = 100)
public abstract class ContainerScrollLayerMixin extends Screen {

    protected ContainerScrollLayerMixin(Component title) {
        super(title);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }
}
