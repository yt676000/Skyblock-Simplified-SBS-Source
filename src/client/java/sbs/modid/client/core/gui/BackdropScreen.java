/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.gui;

import net.minecraft.client.gui.components.Renderable;

/**
 * Gives every screen {@code addRenderableOnly} back, which Minecraft 26.4 removed. The build puts this
 * interface on {@code Screen} ({@code loom:injected_interfaces} in fabric.mod.json) and
 * {@code ScreenBackdropMixin} implements it, so a screen reads the same on every Minecraft version.
 */
public interface BackdropScreen {

    /** Draws {@code layer} in the order it was added among the widgets, without making it one. */
    default <T extends Renderable> T addRenderableOnly(T layer) {
        throw new IllegalStateException("ScreenBackdropMixin did not apply");
    }
}
