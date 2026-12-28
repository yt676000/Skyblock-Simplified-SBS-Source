/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The cursor a frame is drawn with. Go through {@code GuiMouse}, which puts it back. */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsMouseAccessor {

    @Accessor("mouseX")
    int skyblockSimplified$mouseX();

    @Accessor("mouseY")
    int skyblockSimplified$mouseY();

    @Mutable
    @Final
    @Accessor("mouseX")
    void skyblockSimplified$setMouseX(int mouseX);

    @Mutable
    @Final
    @Accessor("mouseY")
    void skyblockSimplified$setMouseY(int mouseY);
}
