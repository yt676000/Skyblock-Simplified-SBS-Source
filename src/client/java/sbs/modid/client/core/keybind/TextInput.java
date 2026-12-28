/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.keybind;

/**
 * Asks the game for typed characters while one of SBS's own text fields has the focus.
 *
 * <p>Minecraft 26.2 calls {@code Screen.charTyped} at all times, so there is nothing to ask for. The
 * class exists so that the code calling it is the same on every Minecraft version.
 */
public final class TextInput {

    private TextInput() {
    }

    public static void tick() {
    }
}
