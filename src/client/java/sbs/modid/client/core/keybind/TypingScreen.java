/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.keybind;

/** A screen that draws and fills its own text field instead of using a vanilla {@code EditBox}. */
public interface TypingScreen {

    /** Whether typed characters would land in a field right now. Asked once per tick. */
    boolean typing();
}
