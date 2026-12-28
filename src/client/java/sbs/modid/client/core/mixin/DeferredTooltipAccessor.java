/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The one tooltip queued for this frame, so {@code ScreenForeground} can draw it above the windows. */
@Mixin(GuiGraphicsExtractor.class)
public interface DeferredTooltipAccessor {

    @Accessor("deferredTooltip")
    Runnable skyblockSimplified$deferredTooltip();

    @Accessor("deferredTooltip")
    void skyblockSimplified$setDeferredTooltip(Runnable tooltip);
}
