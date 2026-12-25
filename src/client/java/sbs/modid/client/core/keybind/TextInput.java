/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.keybind;

import com.mojang.blaze3d.platform.TextInputManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import sbs.modid.client.economy.auctions.ui.AhFlipDesk;
import sbs.modid.client.economy.bazaar.ui.BestFlipsOverlay;
import sbs.modid.client.economy.calculator.CalculatorOverlay;
import sbs.modid.client.economy.pricehistory.ui.PriceBrowserManager;
import sbs.modid.client.economy.recipe.logic.SearchHighlightState;
import sbs.modid.client.economy.recipe.ui.RecipeOverlay;
import sbs.modid.client.helper.storage.StorageOverviewOverlay;

/**
 * Asks the game for typed characters while one of SBS's own text fields has the focus.
 *
 * <p>Since 26.3 {@code Screen.charTyped} is only called between a {@code startTextInput} and its
 * {@code stopTextInput}. Vanilla does both from {@code EditBox.setFocused}, which covers every field
 * built on it; the hand-drawn ones have no such moment, and a new one would silently take no
 * letters. So the question is asked in one place, every tick: {@link TypingScreen} for screens, the
 * overlays below for everything drawn over a container.
 *
 * <p>Asking again every tick is also what survives a screen change, where vanilla switches text
 * input off. {@code startTextInput} does nothing but note the owner when it is already on.
 */
public final class TextInput {

    private static final Object OWNER = new Object();

    private static boolean on;

    private TextInput() {
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        TextInputManager input = minecraft.textInputManager();
        Screen screen = minecraft.gui.screen();
        if (screen != null && wanted(screen)) {
            input.startTextInput(OWNER);
            on = true;
        } else if (on) {
            on = false;
            input.stopTextInput(OWNER);
            // A vanilla box that kept its focus meanwhile would otherwise be left without letters.
            if (focusedLeaf(screen) instanceof EditBox box && box.canConsumeInput()) {
                minecraft.onTextInputFocusChange(box, true);
            }
        }
    }

    private static boolean wanted(Screen screen) {
        return screen instanceof TypingScreen own && own.typing()
                || PriceBrowserManager.getInstance().isAnyTypingFocused()
                || BestFlipsOverlay.getInstance().typing()
                || StorageOverviewOverlay.getInstance().typing()
                || CalculatorOverlay.getInstance().typing()
                || AhFlipDesk.getInstance().typing()
                || RecipeOverlay.getInstance().active() && SearchHighlightState.getInstance().isSearchFocused();
    }

    private static GuiEventListener focusedLeaf(Screen screen) {
        GuiEventListener at = screen;
        while (at instanceof ContainerEventHandler parent && parent.getFocused() != null) {
            at = parent.getFocused();
        }
        return at;
    }
}
