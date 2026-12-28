/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Gives the sign screen the two methods the other sign mixins inject into. Since Minecraft 26.4 the
 * sign's lines are text fields, and the screen itself no longer draws or takes characters. The low
 * priority puts these in place before the others look for them.
 */
@Mixin(value = AbstractSignEditScreen.class, priority = 100)
public abstract class SignScreenLayerMixin extends Screen {

    protected SignScreenLayerMixin(Component title) {
        super(title);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return super.charTyped(event);
    }
}
