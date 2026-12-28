/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.gui;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;

/** Types into a sign. Since Minecraft 26.4 each of its lines is a text field of its own. */
public final class SignLines {

    private SignLines() {
    }

    /** Replaces the text of line {@code index}; the sign takes it over as if it had been typed. */
    public static void write(AbstractSignEditScreen sign, int index, String text) {
        int line = 0;
        for (GuiEventListener child : sign.children()) {
            if (child instanceof EditBox field && line++ == index) {
                field.setValue(text);
                return;
            }
        }
    }
}
